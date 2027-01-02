package com.edu360.api.institution.dto;
import java.util.List; import java.util.UUID;
public record PeriodStructureResponse(UUID periodStructureId,String name,String institutionType,UUID academicSessionId,UUID classGroupId,
 String groupName,List<UUID> classIds,String programName,UUID programId,UUID programYearId,UUID semesterId,List<Integer> workingDays,List<Slot> slots) {
 public record Slot(int slotOrder,Integer periodNo,String startTime,String endTime,boolean isBreak,String breakLabel) {}
}