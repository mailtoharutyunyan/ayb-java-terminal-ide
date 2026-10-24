package am.ayb.lsp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdtlsCommandTest {

    @TempDir
    Path home;

    @Test
    void startsTheEquinoxLauncherWithConfigAndData() throws IOException {
        Path launcher = fakeLauncher();

        List<String> command = JdtlsCommand.build(Path.of("/jdk/bin/java"), 25, home, Path.of("/cache/config"), Path.of("/cache/data"));

        assertThat(command.getFirst()).isEqualTo("/jdk/bin/java");
        assertThat(command).containsSequence("-jar", launcher.toString())
                .containsSequence("-configuration", "/cache/config")
                .containsSequence("-data", "/cache/data")
                .contains("-Declipse.application=org.eclipse.jdt.ls.core.id1")
                .contains("-Djava.import.generatesMetadataFilesAtProjectRoot=false");
    }

    @Test
    void liftsXmlLimitsOnlyOnNewJdks() throws IOException {
        fakeLauncher();

        assertThat(JdtlsCommand.build(Path.of("java"), 25, home, home, home)).contains("-Djdk.xml.totalEntitySizeLimit=0");
        assertThat(JdtlsCommand.build(Path.of("java"), 21, home, home, home)).doesNotContain("-Djdk.xml.totalEntitySizeLimit=0");
    }

    @Test
    void failsClearlyWhenTheLauncherIsMissing() throws IOException {
        Files.createDirectories(home.resolve("plugins"));

        assertThatThrownBy(() -> JdtlsCommand.build(Path.of("java"), 25, home, home, home))
                .hasMessageContaining("No equinox launcher jar");
    }

    @Test
    void givesEachProjectItsOwnStableDataDirectory() {
        Path workspaces = Path.of("/cache/workspaces");

        Path first = JdtlsCommand.dataDirectoryFor(Path.of("/work/shop"), workspaces);
        Path again = JdtlsCommand.dataDirectoryFor(Path.of("/work/./shop"), workspaces);
        Path other = JdtlsCommand.dataDirectoryFor(Path.of("/other/shop"), workspaces);

        assertThat(first).isEqualTo(again).hasParentRaw(workspaces);
        assertThat(first.getFileName().toString()).startsWith("shop-");
        assertThat(first).isNotEqualTo(other);
    }

    private Path fakeLauncher() throws IOException {
        Path plugins = Files.createDirectories(home.resolve("plugins"));
        Files.createFile(plugins.resolve("org.eclipse.jdt.ls.core_1.63.0.jar"));
        return Files.createFile(plugins.resolve("org.eclipse.equinox.launcher_1.8.0.v20260804-1928.jar"));
    }
}
