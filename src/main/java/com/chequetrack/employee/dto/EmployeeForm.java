package com.chequetrack.employee.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class EmployeeForm {

    private Long id;
    private Long version;
    private Long branchId;

    @NotBlank(message = "Enter the employee code.")
    @Pattern(regexp = "[A-Za-z0-9_-]{1,16}", message = "Use up to 16 letters, digits, - or _.")
    private String code;

    @NotBlank(message = "Enter the name.")
    @Size(max = 150)
    private String fullName;

    @Size(max = 100)
    private String designation;

    @Size(max = 100)
    private String department;

    @Size(max = 50)
    private String phone;

    @Email(message = "Enter a valid email address.")
    @Size(max = 150)
    private String email;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate joinDate;

    private Long bankBranchId;

    @Pattern(regexp = "^$|[0-9A-Za-z-]{4,30}", message = "Use 4-30 digits, letters or -.")
    private String bankAccountNumber;

    @NotNull(message = "Enter the monthly salary (0 if none).")
    @DecimalMin(value = "0.00", message = "The salary cannot be negative.")
    @Digits(integer = 13, fraction = 2, message = "Up to 13 digits and 2 decimal places.")
    private BigDecimal monthlySalary = BigDecimal.ZERO;
}
