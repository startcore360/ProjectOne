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
 @Test void rejectsRoomCapacityOutsideOneToTenThousand(){
  var permissions=org.mockito.Mockito.mock(com.edu360.api.rbac.PermissionEvaluatorService.class);
  var institutions=org.mockito.Mockito.mock(InstitutionRepository.class);
  org.mockito.Mockito.when(institutions.findById(org.mockito.ArgumentMatchers.any())).thenReturn(java.util.Optional.of(new Institution()));
  var s=new PeriodStructureService(null,institutions,permissions);
  var actor=new com.edu360.api.rbac.RbacPrincipal(java.util.UUID.randomUUID(),java.util.UUID.randomUUID());
  var inst=java.util.UUID.randomUUID();
  // 0 used to reach the database and fail with a server error (ck_room_capacity is 1 to 10,000).
  assertThatThrownBy(()->s.createRoom(actor,inst,"Room 101","CLASSROOM",0)).hasMessageContaining("1 to 10,000");
  assertThatThrownBy(()->s.createRoom(actor,inst,"Room 101","CLASSROOM",10001)).hasMessageContaining("1 to 10,000");
 }

 private static PeriodStructureService bulkService(org.springframework.jdbc.core.JdbcTemplate jdbc){
  var permissions=org.mockito.Mockito.mock(com.edu360.api.rbac.PermissionEvaluatorService.class);
  var institutions=org.mockito.Mockito.mock(InstitutionRepository.class);
  org.mockito.Mockito.when(institutions.findById(org.mockito.ArgumentMatchers.any())).thenReturn(java.util.Optional.of(new Institution()));
  return new PeriodStructureService(jdbc,institutions,permissions);
 }
 private static PeriodStructureController.RoomRequest room(String name,String kind,Integer capacity){return new PeriodStructureController.RoomRequest(name,kind,capacity);}

 @Test void bulkRoomsSaveNothingAndListEveryProblem(){
  var jdbc=org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
  org.mockito.Mockito.when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.eq(String.class),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenReturn(List.of("Room 101"));
  var s=bulkService(jdbc);
  var actor=new com.edu360.api.rbac.RbacPrincipal(java.util.UUID.randomUUID(),java.util.UUID.randomUUID());
  assertThatThrownBy(()->s.createRooms(actor,java.util.UUID.randomUUID(),List.of(
    room("room  101","CLASSROOM",40),room("Lab 1","LAB",0),room("Hall","HALL",null),room("hall","HALL",null),room("","OTHER",null))))
   .hasMessageContaining("No rooms were saved")
   .hasMessageContaining("room  101: a room with this name already exists")
   .hasMessageContaining("Lab 1: seats must be from 1 to 10,000")
   .hasMessageContaining("hall: this name is in the list twice")
   .hasMessageContaining("Room 5: enter a name");
  org.mockito.Mockito.verify(jdbc,org.mockito.Mockito.never()).batchUpdate(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.<List<Object[]>>any());
 }

 @Test void bulkRoomsInsertAllInOneBatch(){
  var jdbc=org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
  org.mockito.Mockito.when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.eq(String.class),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
  var s=bulkService(jdbc);
  var actor=new com.edu360.api.rbac.RbacPrincipal(java.util.UUID.randomUUID(),java.util.UUID.randomUUID());
  var created=s.createRooms(actor,java.util.UUID.randomUUID(),List.of(room("Room 101","classroom",40),room("Lab 109","LAB",30)));
  assertThat(created).hasSize(2);
  org.mockito.Mockito.verify(jdbc).batchUpdate(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.<List<Object[]>>argThat(rows->rows.size()==2&&"CLASSROOM".equals(rows.get(0)[4])));
 }

 @Test void bulkRoomsRefuseAnEmptyOrHugeList(){
  var s=bulkService(org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class));
  var actor=new com.edu360.api.rbac.RbacPrincipal(java.util.UUID.randomUUID(),java.util.UUID.randomUUID());
  assertThatThrownBy(()->s.createRooms(actor,java.util.UUID.randomUUID(),List.of())).hasMessageContaining("at least one room");
  var many=java.util.Collections.nCopies(501,room("Room","CLASSROOM",null));
  assertThatThrownBy(()->s.createRooms(actor,java.util.UUID.randomUUID(),many)).hasMessageContaining("at most 500");
 }
}
