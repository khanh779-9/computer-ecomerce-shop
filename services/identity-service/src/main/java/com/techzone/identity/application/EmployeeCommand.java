package com.techzone.identity.application;

/** Input for admin employee create/update use cases. */
public record EmployeeCommand(
        String email,
        String fullName,
        String phone,
        String password,
        String role
) {
}
