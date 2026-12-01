package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class StaffImportRoleHierarchyTest {
    @Autowired JdbcTemplate jdbc;

    @Test void everySeededStandardRoleHasAnExplicitHierarchyRank() {
        List<String> standardRoles=jdbc.queryForList("select role_code from ref.standard_role",String.class);
        assertThat(standardRoles).isNotEmpty();
        assertThat(StaffImportRoleHierarchy.missingStandardRoles(standardRoles)).isEmpty();
    }
}
