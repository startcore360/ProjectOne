package com.edu360.api.institution;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode; import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.time.LocalTime; import java.util.List; import org.junit.jupiter.api.Test;
import com.edu360.api.institution.dto.PeriodStructureRequest;
class PeriodStructureServiceValidationTest {
 @Test void acceptsPeriodsWithLunchBreak(){var s=new PeriodStructureService(null,null,null);assertThatCode(()->s.validateSlots(List.of(new PeriodStructureRequest.Slot(1,1,LocalTime.of(8,0),LocalTime.of(8,40),false,null),new PeriodStructureRequest.Slot(2,null,LocalTime.of(8,40),LocalTime.of(9,10),true,"Lunch"),new PeriodStructureRequest.Slot(3,2,LocalTime.of(9,10),LocalTime.of(9,50),false,null)))).doesNotThrowAnyException();}
 @Test void rejectsOverlap(){var s=new PeriodStructureService(null,null,null);assertThatThrownBy(()->s.validateSlots(List.of(new PeriodStructureRequest.Slot(1,1,LocalTime.of(8,0),LocalTime.of(8,40),false,null),new PeriodStructureRequest.Slot(2,2,LocalTime.of(8,30),LocalTime.of(9,10),false,null)))).hasMessageContaining("overlap");}
 @Test void rejectsDuplicatePeriodNumber(){var s=new PeriodStructureService(null,null,null);assertThatThrownBy(()->s.validateSlots(List.of(new PeriodStructureRequest.Slot(1,1,LocalTime.of(8,0),LocalTime.of(8,40),false,null),new PeriodStructureRequest.Slot(2,1,LocalTime.of(8,40),LocalTime.of(9,20),false,null)))).hasMessageContaining("unique number");}

 @Test void rejectsWorkingDaysOutsideOneToSeven(){var s=new PeriodStructureService(null,null,null);assertThatThrownBy(()->s.validateDays(List.of(0,8))).hasMessageContaining("working days");}
 @Test void rejectsDuplicateWorkingDays(){var s=new PeriodStructureService(null,null,null);assertThatThrownBy(()->s.validateDays(List.of(1,1))).hasMessageContaining("working days");}
 @Test void exposesApprovedDefaultTemplates(){var s=new PeriodStructureService(null,null,null);assertThat(s.template("SCHOOL_STANDARD")).hasSize(9);assertThat(s.template("SCHOOL_PRIMARY")).hasSize(7);assertThat(s.template("COLLEGE_STANDARD")).hasSize(7);}
 @Test void rejectsEndTimeBeforeStartTime(){var s=new PeriodStructureService(null,null,null);assertThatThrownBy(()->s.validateSlots(List.of(new PeriodStructureRequest.Slot(1,1,LocalTime.of(9,0),LocalTime.of(8,0),false,null)))).hasMessageContaining("end after it starts");}
}