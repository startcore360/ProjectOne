package com.edu360.api.institution;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.institution.dto.WeeklyOffRuleRequest;
import com.edu360.api.institution.dto.WeeklyOffRuleResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

import lombok.RequiredArgsConstructor;

/**
 * WHAT: WEEKLY_OFF_SET ("Set the weekly-off pattern") - College Admin, School Admin; own
 * institution. Writes/reads app.weekly_off_rule - e.g. Sunday ALL + alternate Saturdays (ODD/EVEN)
 * [CL-03]. institutionId comes from the request body, same reasoning as CalendarEventService.
 */
@Service
@RequiredArgsConstructor
public class WeeklyOffRuleService {

    private final WeeklyOffRuleRepository weeklyOffRuleRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;

    @Transactional
    public WeeklyOffRuleResponse setRule(RbacPrincipal principal, WeeklyOffRuleRequest request) {
        permissionEvaluatorService.authorize(principal, "WEEKLY_OFF_SET",
                RbacScope.institution(request.institutionId()), RbacTarget.NONE);

        if (request.dayOfWeek() < 1 || request.dayOfWeek() > 7) {
            throw new IllegalArgumentException("dayOfWeek must be between 1 (Monday) and 7 (Sunday).");
        }
        String occurrence = request.occurrence() == null ? "ALL" : request.occurrence();
        if (!occurrence.equals("ALL") && !occurrence.equals("ODD") && !occurrence.equals("EVEN")) {
            throw new IllegalArgumentException("occurrence must be ALL, ODD or EVEN.");
        }
        if (request.effectiveTo() != null && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new IllegalArgumentException("effectiveTo must not be before effectiveFrom.");
        }

        String dayType = normalizeDayType(request.dayType());
        WeeklyOffRule rule = new WeeklyOffRule();
        rule.setDayType(dayType);
        rule.setHalfDayPeriods(normalizeHalfDayPeriods(dayType, request.halfDayPeriods()));
        rule.setWeeklyOffRuleId(UUID.randomUUID());
        rule.setTenantId(principal.tenantId());
        rule.setInstitutionId(request.institutionId());
        rule.setDayOfWeek(request.dayOfWeek());
        rule.setOccurrence(occurrence);
        rule.setEffectiveFrom(request.effectiveFrom());
        rule.setEffectiveTo(request.effectiveTo());
        rule.setCreatedBy(principal.userAccountId());
        rule.setUpdatedBy(principal.userAccountId());
        weeklyOffRuleRepository.save(rule);

        return toResponse(rule);
    }

    /** Change a rule: a different day, kind (off or half day), occurrence or dates. */
    @Transactional
    public WeeklyOffRuleResponse updateRule(RbacPrincipal principal, UUID ruleId, WeeklyOffRuleRequest request) {
        WeeklyOffRule rule = findOwned(principal, ruleId);
        permissionEvaluatorService.authorize(principal, "WEEKLY_OFF_SET",
                RbacScope.institution(rule.getInstitutionId()), RbacTarget.NONE);
        if (request.dayOfWeek() < 1 || request.dayOfWeek() > 7) {
            throw new IllegalArgumentException("dayOfWeek must be between 1 (Monday) and 7 (Sunday).");
        }
        String occurrence = request.occurrence() == null ? "ALL" : request.occurrence();
        if (!occurrence.equals("ALL") && !occurrence.equals("ODD") && !occurrence.equals("EVEN")) {
            throw new IllegalArgumentException("occurrence must be ALL, ODD or EVEN.");
        }
        if (request.effectiveTo() != null && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new IllegalArgumentException("effectiveTo must not be before effectiveFrom.");
        }
        rule.setDayOfWeek(request.dayOfWeek());
        rule.setOccurrence(occurrence);
        rule.setDayType(normalizeDayType(request.dayType()));
        rule.setHalfDayPeriods(normalizeHalfDayPeriods(rule.getDayType(), request.halfDayPeriods()));
        rule.setEffectiveFrom(request.effectiveFrom());
        rule.setEffectiveTo(request.effectiveTo());
        rule.setUpdatedBy(principal.userAccountId());
        weeklyOffRuleRepository.save(rule);
        return toResponse(rule);
    }

    @Transactional
    public void deleteRule(RbacPrincipal principal, UUID ruleId) {
        WeeklyOffRule rule = findOwned(principal, ruleId);
        permissionEvaluatorService.authorize(principal, "WEEKLY_OFF_SET",
                RbacScope.institution(rule.getInstitutionId()), RbacTarget.NONE);
        weeklyOffRuleRepository.delete(rule);
    }

    private WeeklyOffRule findOwned(RbacPrincipal principal, UUID ruleId) {
        return weeklyOffRuleRepository.findById(ruleId)
                .filter(rule -> principal.tenantId().equals(rule.getTenantId()))
                .orElseThrow(() -> new com.edu360.api.exception.ResourceNotFoundException("Weekly-off rule not found."));
    }

    /** Only a half day carries a period count, and it must be a real number of periods. */
    private static Short normalizeHalfDayPeriods(String dayType, Short periods) {
        if (!"HALF_DAY".equals(dayType) || periods == null) return null;
        if (periods < 1 || periods > 20) {
            throw new IllegalArgumentException("A half day holds between 1 and 20 periods.");
        }
        return periods;
    }

    private static String normalizeDayType(String dayType) {
        if (dayType == null || dayType.isBlank()) return "OFF";
        if (!dayType.equals("OFF") && !dayType.equals("HALF_DAY")) {
            throw new IllegalArgumentException("dayType must be OFF or HALF_DAY.");
        }
        return dayType;
    }

    @Transactional(readOnly = true)
    public List<WeeklyOffRuleResponse> listRules(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "WEEKLY_OFF_SET",
                RbacScope.institution(institutionId), RbacTarget.NONE);

        return weeklyOffRuleRepository
                .findByTenantIdAndInstitutionIdOrderByDayOfWeekAsc(principal.tenantId(), institutionId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private WeeklyOffRuleResponse toResponse(WeeklyOffRule rule) {
        return new WeeklyOffRuleResponse(
                rule.getWeeklyOffRuleId(),
                rule.getInstitutionId(),
                rule.getDayOfWeek(),
                rule.getOccurrence(),
                rule.getDayType(),
                rule.getHalfDayPeriods(),
                rule.getEffectiveFrom(),
                rule.getEffectiveTo());
    }
}
