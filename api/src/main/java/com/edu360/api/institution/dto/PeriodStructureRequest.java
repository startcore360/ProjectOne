package com.edu360.api.institution.dto;
import java.time.LocalTime; import java.util.List; import java.util.UUID;
import jakarta.validation.Valid; import jakarta.validation.constraints.*;
public record PeriodStructureRequest(@NotNull UUID academicSessionId,@NotBlank @Size(min=2,max=100) String name,
 @NotNull @Size(min=1,max=7) List<Integer> workingDays,UUID classGroupId,@Size(max=80) String classGroupName,
 List<UUID> classIds,UUID programId,UUID programYearId,UUID semesterId,@NotNull @Size(min=1,max=40) List<@Valid Slot> slots) {
 public record Slot(Integer slotOrder,Integer periodNo,LocalTime startTime,LocalTime endTime,boolean isBreak,String breakLabel) {}
}