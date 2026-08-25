package com.serp.web;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveType;
import com.serp.repository.EmployeeRepository;
import com.serp.security.CurrentUser;
import com.serp.service.LeaveRequestService;
import com.serp.web.dto.hr.LeaveRequestDto;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.B (İzin Talepleri Listesi). */
@RestController
@RequestMapping("/api/hr/leave-requests")
public class LeaveRequestController {

    private final LeaveRequestService leaveRequestService;
    private final EmployeeRepository employeeRepository;

    public LeaveRequestController(LeaveRequestService leaveRequestService, EmployeeRepository employeeRepository) {
        this.leaveRequestService = leaveRequestService;
        this.employeeRepository = employeeRepository;
    }

    @GetMapping
    public List<LeaveRequestDto> list() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, String> namesById = employeeRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(Employee::getId, Employee::getFullName));
        return leaveRequestService.list(companyId).stream().map(lr -> toDto(lr, namesById)).toList();
    }

    @PostMapping
    public LeaveRequestDto create(@RequestBody LeaveRequestDto request) {
        Long companyId = CurrentUser.get().companyId();
        LeaveRequest created = leaveRequestService.create(companyId, fromDto(request));
        return toDto(created, nameLookup(companyId));
    }

    @PostMapping("/{id}/approve")
    public LeaveRequestDto approve(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(leaveRequestService.approve(companyId, id), nameLookup(companyId));
    }

    @PostMapping("/{id}/reject")
    public LeaveRequestDto reject(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(leaveRequestService.reject(companyId, id), nameLookup(companyId));
    }

    private Map<Long, String> nameLookup(Long companyId) {
        return employeeRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(Employee::getId, Employee::getFullName));
    }

    private LeaveRequestDto toDto(LeaveRequest lr, Map<Long, String> namesById) {
        LeaveRequestDto dto = new LeaveRequestDto();
        dto.setId(lr.getId());
        dto.setEmployeeId(lr.getEmployeeId());
        dto.setEmployeeName(namesById.getOrDefault(lr.getEmployeeId(), "#" + lr.getEmployeeId()));
        dto.setLeaveType(lr.getLeaveType() == null ? null : lr.getLeaveType().name());
        dto.setStartDate(lr.getStartDate());
        dto.setEndDate(lr.getEndDate());
        dto.setTotalDays(lr.getTotalDays());
        dto.setNetDays(lr.getNetDays());
        dto.setStatus(lr.getStatus() == null ? null : lr.getStatus().name());
        dto.setReason(lr.getReason());
        return dto;
    }

    private LeaveRequest fromDto(LeaveRequestDto dto) {
        LeaveRequest lr = new LeaveRequest();
        lr.setEmployeeId(dto.getEmployeeId());
        lr.setLeaveType(dto.getLeaveType() == null ? null : LeaveType.valueOf(dto.getLeaveType()));
        lr.setStartDate(dto.getStartDate());
        lr.setEndDate(dto.getEndDate());
        lr.setReason(dto.getReason());
        return lr;
    }
}
