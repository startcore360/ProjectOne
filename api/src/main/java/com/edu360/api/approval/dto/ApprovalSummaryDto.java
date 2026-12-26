package com.edu360.api.approval.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record ApprovalSummaryDto(
        UUID approvalRequestId,
        String processCode,
        String status,
        short currentStepNo,
        SubjectRef subject,
        List<ApprovalStepDto> steps
) {
    /**
     * {@code feeStructure}, {@code examTimetable} and {@code examMarks} are filled only for their own kind of request;
     * null there means "could not be read", and the screen then blocks approving.
     */
    public record SubjectRef(String type, UUID id, String display,
            UUID documentFileId, String documentScanStatus, FeeStructureDetail feeStructure,
            ExamTimetableDetail examTimetable, ExamMarksDetail examMarks) {}

    /** EX-11: every paper of an exam timetable. */
    public record ExamTimetableDetail(String cycleName, LocalDate startDate, LocalDate endDate, List<ExamPaper> papers) {}

    public record ExamPaper(String subject, String className, LocalDate examDate, LocalTime startTime, LocalTime endTime,
            BigDecimal maxMarks, BigDecimal passMarks, String room, List<String> invigilators) {}

    /** EX-17: the marks of one section for one paper, and who sent them. */
    public record ExamMarksDetail(String subject, String section, String cycleName, LocalDate examDate,
            BigDecimal maxMarks, BigDecimal passMarks, String submittedBy, List<StudentMark> students) {}

    public record StudentMark(String studentName, String studentCode, BigDecimal marks, boolean absent) {}

    /** {@code appliesTo} is a class name, or program, year and semester when {@code college} is true. */
    public record FeeStructureDetail(String appliesTo, boolean college, String academicYear,
            BigDecimal totalAmount, List<FeeItem> items, List<FeeInstalment> instalments) {}

    public record FeeItem(String name, BigDecimal amount) {}

    public record FeeInstalment(int number, LocalDate dueDate, BigDecimal amount) {}
}
