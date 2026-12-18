package de.friseur.friseur.service;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record Registration(
        @NotBlank(message = "Name is required.")
        @Size(max = 255, message = "Name must be at most 255 characters.") String username,
        @NotBlank(message = "Email is required.")
        @Email(message = "Enter a valid email address.")
        @Size(max = 255, message = "Email must be at most 255 characters.") String email,
        @Pattern(regexp = "\\+?[0-9() .-]{3,32}", message = "Enter a valid phone number.") String phone,
        @NotBlank(message = "Password is required.")
        @Size(min = 8, message = "Password must contain at least 8 characters.") String password) {
}
