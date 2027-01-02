package com.edu360.api.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.design.DocumentDataReader;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.files.SafeUpload;
import com.edu360.api.files.SafeUploadTest;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.security.RateLimitService;
import com.edu360.api.student.TeacherSectionAccess;

class PersonPhotoServiceTest {
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), worker = UUID.randomUUID(), student = UUID.randomUUID();
    private final UUID oldPhoto = UUID.randomUUID();
    private final TenantPrincipal principal = new TenantPrincipal(tenant, worker, UserType.STAFF, "Office", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final TeacherSectionAccess teachers = mock(TeacherSectionAccess.class);
    private final FileObjectRepository files = mock(FileObjectRepository.class);
    private final LocalFileStorage storage = mock(LocalFileStorage.class);
    private final DocumentDataReader reader = mock(DocumentDataReader.class);
    private FileScanner.ScanResult scan = FileScanner.ScanResult.CLEAN;
    private Set<String> granted = Set.of("STUDENT_SEARCH", "STUDENT_RECORD_EDIT");

    private PersonPhotoService service() {
        return new PersonPhotoService(jdbc, permissions, teachers, files, storage, new SafeUpload(content -> scan), reader,
                mock(RateLimitService.class), mock(AuditLogService.class));
    }

    @BeforeEach
    void setUp() throws Exception {
        when(jdbc.query(contains("FROM app.student_profile"), any(RowMapper.class), any(Object[].class))).thenAnswer(call -> {
            if (!call.getArgument(3).equals(student)) return List.of();
            ResultSet row = mock(ResultSet.class);
            when(row.getObject(1, UUID.class)).thenReturn(school);
            when(row.getObject(2, UUID.class)).thenReturn(oldPhoto);
            return List.of(((RowMapper<?>) call.getArgument(1)).mapRow(row, 0));
        });
        when(permissions.targetScope(any(), eq(school), isNull())).thenReturn(RbacScope.institution(school));
        when(permissions.can(any(), anyString(), any(), any())).thenAnswer(call -> {
            return granted.contains(call.<String>getArgument(1)) ? com.edu360.api.rbac.PermissionDecision.allow()
                    : com.edu360.api.rbac.PermissionDecision.deny("NO", "no");
        });
        when(storage.store(any(), any(), any())).thenReturn("key");
        when(files.save(any())).thenAnswer(call -> call.getArgument(0));
        when(files.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void savesACleanPhotoToTheProfileAndEndsTheOldOne() {
        FileObject old = FileObject.builder().status("ACTIVE").build();
        when(files.findById(new FileObjectId(tenant, oldPhoto))).thenReturn(Optional.of(old));

        PersonPhotoService.Saved saved = service().save(principal, PersonPhotoService.Person.STUDENT, student, SafeUploadTest.jpeg(300, 400), "ip");

        assertThat(saved).isEqualTo(new PersonPhotoService.Saved(300, 400));
        ArgumentCaptor<FileObject> file = ArgumentCaptor.forClass(FileObject.class);
        // BC-3: written before the profile points at it, or the database refuses the link.
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(files, jdbc);
        order.verify(files).saveAndFlush(file.capture());
        order.verify(jdbc).update(contains("photo_file_id"), any(Object[].class));
        verify(files).save(old);
        // The institution marks it as an office upload, so it can never be taken for the worker's own photo.
        assertThat(file.getAllValues().getFirst().getInstitutionId()).isEqualTo(school);
        assertThat(file.getAllValues().getFirst().getPurpose()).isEqualTo("PROFILE_PHOTO");
        assertThat(old.getStatus()).isEqualTo("DELETED");
        verify(jdbc).update(contains("UPDATE app.student_profile SET photo_file_id"), any(UUID.class), eq(worker), eq(tenant), eq(student));
    }

    @Test
    void refusesUnsafeAndWrongFiles() {
        scan = FileScanner.ScanResult.INFECTED;
        assertThatThrownBy(() -> service().save(principal, PersonPhotoService.Person.STUDENT, student, SafeUploadTest.jpeg(30, 40), "ip")).hasMessageContaining("not safe");
        scan = FileScanner.ScanResult.CLEAN;
        assertThatThrownBy(() -> service().save(principal, PersonPhotoService.Person.STUDENT, student, "MZ program".getBytes(), "ip")).hasMessageContaining("not a picture");
        verify(storage, never()).store(any(), any(), any());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void someoneWhoOnlyIssuesCardsMaySeeButNotChange() {
        granted = Set.of("ID_CARD_ISSUE");
        service().read(principal, PersonPhotoService.Person.STUDENT, student);
        verify(reader).photo(eq(tenant), eq(school), eq("STUDENT"), eq(student), isNull(), anyInt());
        assertThatThrownBy(() -> service().remove(principal, PersonPhotoService.Person.STUDENT, student)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void anotherSchoolAndAnUnknownPersonLookTheSame() {
        granted = Set.of();
        assertThatThrownBy(() -> service().read(principal, PersonPhotoService.Person.STUDENT, student))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Student not found.");
        assertThatThrownBy(() -> service().read(principal, PersonPhotoService.Person.STUDENT, UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Student not found.");
    }

    @Test
    void aSubjectTeacherCannotChangeAPhoto() {
        when(teachers.isRestricted()).thenReturn(true);
        when(teachers.requireStudent(tenant, worker, student)).thenReturn(TeacherSectionAccess.Level.BASIC);
        assertThatThrownBy(() -> service().remove(principal, PersonPhotoService.Person.STUDENT, student)).hasMessageContaining("class teacher");
    }

    @Test
    void removingAPhotoAlsoEndsTheOneThePersonUploaded() {
        UUID account = UUID.randomUUID(), staff = UUID.randomUUID();
        granted = Set.of("STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE");
        when(jdbc.query(contains("FROM app.staff_profile"), any(RowMapper.class), any(Object[].class))).thenAnswer(call -> {
            ResultSet row = mock(ResultSet.class);
            when(row.getObject(1, UUID.class)).thenReturn(school);
            when(row.getObject(3, UUID.class)).thenReturn(account);
            return List.of(((RowMapper<?>) call.getArgument(1)).mapRow(row, 0));
        });
        FileObject own = FileObject.builder().status("ACTIVE").build();
        when(files.findByIdTenantIdAndUploadedByAndInstitutionIdIsNullAndPurpose(tenant, account, "PROFILE_PHOTO")).thenReturn(List.of(own));

        service().remove(principal, PersonPhotoService.Person.STAFF, staff);

        assertThat(own.getStatus()).isEqualTo("DELETED");
        verify(files).save(own);
    }
}
