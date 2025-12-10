// src/main/java/com/sns/backend/controller/ScheduleController.java
package com.sns.backend.controller;

import com.sns.backend.common.ApiResponse;
import com.sns.backend.dto.ScheduleDTO;
import com.sns.backend.entity.Schedule;
import com.sns.backend.security.CustomUserDetails;
import com.sns.backend.service.ScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/schedules")
@RequiredArgsConstructor
public class ScheduleController {

    private final ScheduleService scheduleService;

    /* CREATE */
    @PreAuthorize("isAuthenticated()")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<ScheduleDTO.Response>> create(
            @RequestBody ScheduleDTO.Request dto,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long userId = principal.getUserId();
        Schedule created = scheduleService.create(dto, userId);
        return ResponseEntity.ok(ApiResponse.success(ScheduleDTO.Response.from(created), "일정 생성 성공", 200));
    }

    /* READ (단건) — 본인 소유 검증 */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/{scheduleId}")
    public ResponseEntity<ApiResponse<ScheduleDTO.Response>> get(
            @PathVariable Long scheduleId,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Schedule s = scheduleService.getForUser(scheduleId, principal.getUserId());
        return ResponseEntity.ok(ApiResponse.success(ScheduleDTO.Response.from(s), "일정 조회 성공", 200));
    }

    /* LIST (기간 선택: start/end 없으면 당일) */
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public ResponseEntity<ApiResponse<List<ScheduleDTO.Response>>> list(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end
    ) {
        List<Schedule> list = scheduleService.listForUser(principal.getUserId(), start, end);
        return ResponseEntity.ok(
                ApiResponse.success(list.stream().map(ScheduleDTO.Response::from).toList(), "일정 목록 조회 성공", 200)
        );
    }

    /* UPDATE — 본인 소유 검증 */
    @PreAuthorize("isAuthenticated()")
    @PutMapping(path = "/{scheduleId}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<ScheduleDTO.Response>> update(
            @PathVariable Long scheduleId,
            @RequestBody ScheduleDTO.Request dto,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Schedule updated = scheduleService.update(scheduleId, dto, principal.getUserId());
        return ResponseEntity.ok(ApiResponse.success(ScheduleDTO.Response.from(updated), "일정 수정 성공", 200));
    }

    /* DELETE — 본인 소유 검증 */
    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/{scheduleId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long scheduleId,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        scheduleService.delete(scheduleId, principal.getUserId());
        return ResponseEntity.ok(ApiResponse.success(null, "일정 삭제 성공", 200));
    }
}
