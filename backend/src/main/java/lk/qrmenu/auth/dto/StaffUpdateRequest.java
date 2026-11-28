package lk.qrmenu.auth.dto;

public record StaffUpdateRequest(
        String role,     // optional; one of OWNER|MANAGER|CASHIER|KITCHEN
        String status    // optional; ACTIVE|INACTIVE (DISABLED accepted as alias — Phase 2)
) {}
