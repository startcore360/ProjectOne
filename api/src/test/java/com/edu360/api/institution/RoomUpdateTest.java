package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

/** Edit a room (PUT /rooms/{id}): same checks as Add room, version-checked, duplicate names refused on the name field. */
class RoomUpdateTest {

    private JdbcTemplate jdbc;
    private PermissionEvaluatorService permissions;
    private PeriodStructureService service;
    private final RbacPrincipal actor = new RbacPrincipal(UUID.randomUUID(), UUID.randomUUID());
    private final UUID school = UUID.randomUUID();
    private final UUID room = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        permissions = mock(PermissionEvaluatorService.class);
        InstitutionRepository institutions = mock(InstitutionRepository.class);
        when(institutions.findById(any())).thenReturn(Optional.of(new Institution()));
        service = new PeriodStructureService(jdbc, institutions, permissions);
        when(jdbc.queryForList(anyString(), eq(String.class), any(), any(), any())).thenReturn(List.of("Room 101", "Lab 1"));
    }

    private static String code(Throwable t) { return ((BusinessRuleViolationException) t).getErrorCode(); }
    private static String field(Throwable t) { return ((BusinessRuleViolationException) t).getFieldName(); }

    @Test
    void savesAndReturnsTheNewRowVersion() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("room_id", room, "name", "Room 102", "row_version", 4));

        Map<String, Object> saved = service.updateRoom(actor, school, room, "\"3\"", "  Room 102 ", "classroom", 40);

        assertThat(saved).containsEntry("row_version", 4);
        verify(permissions).authorize(any(), eq("STRUCTURE_MANAGE"), any(), any());
        verify(jdbc).update(anyString(), eq("Room 102"), eq("CLASSROOM"), eq(40), any(), eq(actor.tenantId()), eq(school), eq(room), eq(3));
    }

    @Test
    void duplicateName_ignoringCaseAndSpaces_isA409KeyedToName() {
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, "\"3\"", "room   101", "CLASSROOM", 40))
                .satisfies(t -> {
                    assertThat(code(t)).isEqualTo("DUPLICATE_ROOM_NAME");
                    assertThat(field(t)).isEqualTo("name");
                });
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void uniqueConstraintRace_isStillDuplicateRoomName() {
        when(jdbc.update(anyString(), any(Object[].class))).thenThrow(new DuplicateKeyException("uq_room_name"));
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, "\"3\"", "Hall", "HALL", null))
                .satisfies(t -> assertThat(code(t)).isEqualTo("DUPLICATE_ROOM_NAME"));
    }

    @Test
    void zeroOrTooManySeats_areRefusedOnTheCapacityField() {
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, "\"3\"", "Room 102", "CLASSROOM", 0))
                .hasMessageContaining("1 to 10,000").satisfies(t -> assertThat(field(t)).isEqualTo("capacity"));
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, "\"3\"", "Room 102", "CLASSROOM", 10001))
                .hasMessageContaining("1 to 10,000");
    }

    @Test
    void blankNameOrUnknownKind_areRefused() {
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, "\"3\"", "  ", "CLASSROOM", 10))
                .satisfies(t -> assertThat(code(t)).isEqualTo("ROOM_NAME_REQUIRED"));
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, "\"3\"", "Room 102", "GARAGE", 10))
                .satisfies(t -> assertThat(code(t)).isEqualTo("ROOM_KIND_INVALID"));
    }

    @Test
    void staleVersion_isAVersionConflict() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(), any(), any())).thenReturn(1);
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, "\"2\"", "Room 102", "CLASSROOM", 40))
                .satisfies(t -> assertThat(code(t)).isEqualTo("VERSION_CONFLICT"));
    }

    @Test
    void missingIfMatch_isRefused() {
        assertThatThrownBy(() -> service.updateRoom(actor, school, room, null, "Room 102", "CLASSROOM", 40))
                .satisfies(t -> assertThat(code(t)).isEqualTo("IF_MATCH_REQUIRED"));
    }

    @Test
    void statusChange_withIfMatch_isVersionChecked_andWithoutItStillWorks() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(), any(), any())).thenReturn(1);
        assertThatThrownBy(() -> service.roomStatus(actor, school, room, "INACTIVE", "\"2\""))
                .satisfies(t -> assertThat(code(t)).isEqualTo("VERSION_CONFLICT"));

        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        service.roomStatus(actor, school, room, "INACTIVE");
    }
}
