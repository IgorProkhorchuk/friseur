package de.friseur.friseur.controller;

import de.friseur.friseur.model.Schedule;
import de.friseur.friseur.model.Slot;
import de.friseur.friseur.model.SlotStatus;
import de.friseur.friseur.repository.ScheduleRepository;
import de.friseur.friseur.repository.SlotRepository;
import de.friseur.friseur.service.ScheduleService;
import de.friseur.friseur.service.SlotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

@Controller
@RequestMapping
public class ScheduleController {
    private static final Logger logger = LoggerFactory.getLogger(ScheduleController.class);
    @Autowired
    ScheduleRepository scheduleRepository;
    @Autowired
    ScheduleService scheduleService;

    @Autowired
    SlotRepository slotRepository;
    @Autowired
    SlotService slotService;

    @GetMapping("/admin")
    public String admin() {
        return "admin";
    }

    @GetMapping("/success")
    public String success() {
        return "success";
    }

    @PostMapping("/admin")
    public String setSchedule(@ModelAttribute Schedule schedule,
                              Model model,
                              @RequestHeader(value = "HX-Request", required = false) String hxRequest) {
        logger.info("Received startDate: {}", schedule.getStartDate());
        logger.info("Received endDate: {}", schedule.getEndDate());

        if (schedule.getStartDate() == null || schedule.getEndDate() == null) {
            model.addAttribute("errorMessage", "Start and End Dates are required");
            return isHx(hxRequest) ? "admin :: set-schedule" : "admin";
        }
        if (schedule.getEndDate().isBefore(schedule.getStartDate())) {
            model.addAttribute("errorMessage", "End date must be on or after start date.");
            return isHx(hxRequest) ? "admin :: set-schedule" : "admin";
        }

        if (scheduleService.saveSchedule(schedule)) {
            model.addAttribute("successMessage", "Dates added successfully");
        } else {
            model.addAttribute("errorMessage", "A schedule with overlapping dates already exists.");
        }
        return isHx(hxRequest) ? "admin :: set-schedule" : "admin";
    }

    @GetMapping("/admin/schedule")
    public String editWorkingHours(Model model,
                                   @RequestHeader(value = "HX-Request", required = false) String hxRequest) {
        Schedule latestSchedule = scheduleService.getLatestSchedule();
        if (latestSchedule == null) {
            model.addAttribute("dateRange", List.of());
            model.addAttribute("timeslots", List.of());
            model.addAttribute("errorMessage", "Create a date range before editing time slots.");
            return isHx(hxRequest) ? "create-schedule :: schedule-editor" : "create-schedule";
        }

        List<LocalDateTime> dateRange = scheduleService.createDateRange(latestSchedule);
        List<LocalDateTime> timeslots = scheduleService.createTimeslots(dateRange);
        model.addAttribute("dateRange", dateRange);
        model.addAttribute("timeslots", timeslots);
        return isHx(hxRequest) ? "create-schedule :: schedule-editor" : "create-schedule";
    }
    @PostMapping("/admin/save-schedule")
    public String saveSelectedTimeslots(@RequestParam(name = "selectedTimeslots", required = false) List<String> selectedTimeslots,
                                        RedirectAttributes redirectAttributes) {
        try {
            if (selectedTimeslots == null || selectedTimeslots.isEmpty()) {
                redirectAttributes.addFlashAttribute("errorMessage", "Please select at least one timeslot");
                return "redirect:/admin/schedule";
            }

            int savedCount = scheduleService.saveSelectedTimeslots(selectedTimeslots);
            redirectAttributes.addFlashAttribute("successMessage",
                    String.format("Successfully added %d new timeslots", savedCount));

            logger.info("Successfully saved {} new timeslots", savedCount);
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/admin/schedule";
        } catch (Exception e) {
            logger.error("Error saving timeslots", e);
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Unable to save timeslots. Please refresh the schedule and try again.");
            return "redirect:/admin/schedule";
        }

        return "redirect:/success";
    }

    @GetMapping("/admin/dashboard")
    public String adminDashboard() {
        return "admin-dashboard";
    }

    @GetMapping("/admin/booked")
    public String viewBookedSlots(Model model) {
        var bookedSlots = slotRepository.findAll()
                .stream()
                .filter(slot -> slot.getSlotStatus().toString().equals("RESERVED"))
                .toList();
        model.addAttribute("bookedSlots", bookedSlots);
        return "admin-booked";
    }

    @GetMapping("/admin/schedule/all")
    public String viewAllSlots(Model model) {
        var allSlots = slotRepository.findAll();
        model.addAttribute("slots", allSlots);
        return "admin-schedule-all";
    }

    @GetMapping("/admin/slots/manage")
    public String manageSlots(Model model) {
        var slots = slotRepository.findAll()
                .stream()
                .sorted(Comparator.comparing(Slot::getTimeSlot))
                .toList();

        var slotDates = slots.stream()
                .map(slot -> slot.getTimeSlot().toLocalDate())
                .distinct()
                .sorted()
                .toList();

        model.addAttribute("slots", slots);
        model.addAttribute("slotDates", slotDates);
        return "admin-manage-slots";
    }


    @PostMapping("/admin/slots/toggle/{id}")
    public String toggleSlot(@PathVariable("id") Integer id, RedirectAttributes redirectAttributes) {
        if (!slotService.toggleSlot(id)) {
            redirectAttributes.addFlashAttribute("error", "Slot not found");
            return "redirect:/admin/slots/manage";
        }

        return "redirect:/admin/slots/manage";
    }

    private boolean isHx(String hxHeader) {
        return hxHeader != null && hxHeader.equalsIgnoreCase("true");
    }
}
