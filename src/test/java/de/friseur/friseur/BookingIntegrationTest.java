package de.friseur.friseur;

import de.friseur.friseur.model.Slot;
import de.friseur.friseur.model.SlotStatus;
import de.friseur.friseur.model.User;
import de.friseur.friseur.repository.AppointmentRepository;
import de.friseur.friseur.repository.SlotRepository;
import de.friseur.friseur.repository.UserRepository;
import de.friseur.friseur.service.SalonTime;
import de.friseur.friseur.service.ScheduleService;
import de.friseur.friseur.service.SlotService;
import de.friseur.friseur.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
class BookingIntegrationTest {
    @Autowired SlotService slotService;
    @Autowired ScheduleService scheduleService;
    @Autowired UserService userService;
    @Autowired de.friseur.friseur.service.AppointmentService appointmentService;
    @Autowired UserRepository users;
    @Autowired AppointmentRepository appointments;
    @SpyBean SlotRepository slots;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clearData() {
        String url = jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<String>)
                connection -> connection.getMetaData().getURL());
        assertNotNull(url);
        assertTrue(url.startsWith("jdbc:h2:mem:")
                        || url.matches("jdbc:postgresql://(localhost|127\\.0\\.0\\.1):[0-9]+/friseur_test"),
                "These tests may reset only an in-memory database or the local friseur_test database.");
        jdbc.update("DELETE FROM slot");
        jdbc.update("DELETE FROM appointment");
        jdbc.update("DELETE FROM user_roles");
        jdbc.update("DELETE FROM app_user");
    }

    private User user(String email) {
        User user = new User();
        user.setUsername("Client");
        user.setEmail(email);
        user.setPassword("test-password-hash");
        return users.saveAndFlush(user);
    }

    @Test
    void concurrentBookingsCreateOnlyOneAppointment() throws Exception {
        LocalDateTime time = SalonTime.now().plusDays(1).withNano(0);
        slots.saveAndFlush(new Slot(time, SlotStatus.AVAILABLE));
        int first = user("first@example.com").getUserId();
        int second = user("second@example.com").getUserId();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var results = List.of(first, second).stream().map(id -> executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return slotService.reserveSlot(time, id, "Client", "Haircut");
            })).toList();
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            int successes = 0;
            for (var result : results) {
                if (result.get(15, TimeUnit.SECONDS)) successes++;
            }
            assertEquals(1, successes);
        }
        assertEquals(1, appointments.count());
        assertEquals(SlotStatus.RESERVED, slots.findByTimeSlot(time).getSlotStatus());
    }

    @Test
    void slotSaveFailureRollsBackAppointmentInsert() {
        LocalDateTime time = SalonTime.now().plusDays(1).withNano(0);
        slots.saveAndFlush(new Slot(time, SlotStatus.AVAILABLE));
        int id = user("client@example.com").getUserId();
        doThrow(new IllegalStateException("Simulated slot save failure")).when(slots).save(any(Slot.class));

        assertThrows(IllegalStateException.class,
                () -> slotService.reserveSlot(time, id, "Client", "Haircut"));

        assertEquals(0, appointments.count());
        assertEquals(SlotStatus.AVAILABLE, slots.findByTimeSlot(time).getSlotStatus());
        assertNull(slots.findByTimeSlot(time).getAppointment());
    }

    @Test
    void savingScheduleTwicePreservesExistingSlotAndDoesNotDuplicateTime() {
        LocalDateTime time = SalonTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
        slots.saveAndFlush(new Slot(time, SlotStatus.HIDDEN));
        var formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        List<String> selected = List.of(time.format(formatter), time.plusHours(1).format(formatter),
                time.plusHours(1).format(formatter));

        assertEquals(1, scheduleService.saveSelectedTimeslots(selected));
        assertEquals(0, scheduleService.saveSelectedTimeslots(selected));
        assertEquals(2, slots.count());
        assertEquals(SlotStatus.HIDDEN, slots.findByTimeSlot(time).getSlotStatus());
    }

    @Test
    void databaseRejectsDuplicateSlotTimes() {
        LocalDateTime time = SalonTime.now().plusDays(1).withNano(0);
        slots.saveAndFlush(new Slot(time, SlotStatus.AVAILABLE));
        assertThrows(DataIntegrityViolationException.class,
                () -> slots.saveAndFlush(new Slot(time, SlotStatus.AVAILABLE)));
        assertEquals(1, slots.count());
    }

    @Test
    void multipleRegistrationsWithoutPhoneStoreNull() {
        userService.registerUser("First", "first@example.com", "", "password", "password");
        userService.registerUser("Second", "second@example.com", "  ", "password", "password");
        assertEquals(2, users.count());
        assertNull(users.findByEmail("first@example.com").orElseThrow().getPhone());
        assertNull(users.findByEmail("second@example.com").orElseThrow().getPhone());
    }
    @Test
    void staleSlotUpdateCannotOverwriteABooking() {
        LocalDateTime time = SalonTime.now().plusDays(1).withNano(0);
        slots.saveAndFlush(new Slot(time, SlotStatus.AVAILABLE));
        Slot staleSlot = slots.findByTimeSlot(time);
        int id = user("client@example.com").getUserId();
        assertTrue(slotService.reserveSlot(time, id, "Client", "Haircut"));

        staleSlot.setSlotStatus(SlotStatus.HIDDEN);
        assertThrows(org.springframework.orm.ObjectOptimisticLockingFailureException.class,
                () -> slots.saveAndFlush(staleSlot));
        assertEquals(SlotStatus.RESERVED, slots.findByTimeSlot(time).getSlotStatus());
        assertEquals(1, appointments.count());
    }

    @Test
    void cancelledSlotCanBeBookedAgainWithoutLosingAppointmentHistory() {
        LocalDateTime time = SalonTime.now().plusDays(1).withNano(0);
        slots.saveAndFlush(new Slot(time, SlotStatus.AVAILABLE));
        int first = user("first@example.com").getUserId();
        int second = user("second@example.com").getUserId();
        assertTrue(slotService.reserveSlot(time, first, "First", "Haircut"));
        Long oldAppointment = jdbc.queryForObject("SELECT appointment_id FROM slot WHERE time_slot = ?", Long.class, time);

        appointmentService.cancelUserAppointment(oldAppointment, "first@example.com");
        assertTrue(slotService.reserveSlot(time, second, "Second", "Haircut"));

        assertEquals(2, appointments.count());
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT appointment_status FROM appointment WHERE appointment_id = ?",
                String.class, oldAppointment));
        assertEquals(SlotStatus.RESERVED, slots.findByTimeSlot(time).getSlotStatus());
        assertNotEquals(oldAppointment, slots.findByTimeSlot(time).getAppointment().getAppointmentId());
    }

}
