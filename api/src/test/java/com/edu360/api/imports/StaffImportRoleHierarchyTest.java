package com.edu360.api.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Every standard role seeded by the SQL bundle (sql/ is the only schema authority) must have an
 * explicit rank in {@link StaffImportRoleHierarchy}. The roles are read from the bundle itself so
 * the test needs no database: the unit-test profile runs on H2, where ref.standard_role does not exist.
 */
class StaffImportRoleHierarchyTest {
    private static final Pattern SEED = Pattern.compile(
            "INSERT\\s+INTO\\s+ref\\.standard_role\\s+VALUES\\s*\\(\\s*'([A-Z0-9_]+)'", Pattern.CASE_INSENSITIVE);

    @Test void everySeededStandardRoleHasAnExplicitHierarchyRank() throws IOException {
        Set<String> standardRoles = new TreeSet<>();
        try (Stream<Path> files = Files.list(Path.of("..", "sql"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".sql")).toList()) {
                Matcher m = SEED.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (m.find()) standardRoles.add(m.group(1));
            }
        }
        assertThat(standardRoles).isNotEmpty();
        assertThat(StaffImportRoleHierarchy.missingStandardRoles(standardRoles)).isEmpty();
    }
}
