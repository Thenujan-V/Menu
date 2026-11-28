package lk.qrmenu.auth.dto;

import java.util.List;

public record StaffPageResponse(
        int page,
        int size,
        long totalElements,
        int totalPages,
        List<StaffDto> content
) {}
