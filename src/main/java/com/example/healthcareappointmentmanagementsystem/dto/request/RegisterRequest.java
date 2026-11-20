package com.example.healthcareappointmentmanagementsystem.dto.request;

import com.example.healthcareappointmentmanagementsystem.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * DTO for carrying user registration data.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegisterRequest {

    @NotBlank(message = "First name is required")
    @Size(min = 2, max = 50, message = "First name must be between 2 and 50 characters")
    private String firstName;

    @NotBlank(message = "Last name is required")
    @Size(min = 2, max = 50, message = "Last name must be between 2 and 50 characters")
    private String lastName;

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private String email;

    @NotBlank(message = "Password is required")
    @Size(min = 6, max = 100, message = "Password must be between 6 and 100 characters")
    private String password;

    @NotBlank(message = "Phone number is required")
    @Size(max = 15, message = "Phone number cannot exceed 15 characters")
    private String phoneNumber;

    @NotNull(message = "Role is required")
    private Role role;

    // Optional Patient medical profile details (automatically populated during PATIENT registration)
    @jakarta.validation.constraints.Past(message = "Date of birth must be in the past")
    private java.time.LocalDate dateOfBirth;

    private com.example.healthcareappointmentmanagementsystem.entity.Gender gender;

    private com.example.healthcareappointmentmanagementsystem.entity.BloodGroup bloodGroup;

    @Size(max = 255, message = "Address cannot exceed 255 characters")
    private String address;

    @Size(max = 15, message = "Emergency contact cannot exceed 15 characters")
    private String emergencyContact;

    private String allergies;

    private String medicalHistory;
}
