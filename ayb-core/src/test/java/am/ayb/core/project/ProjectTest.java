package am.ayb.core.project;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectTest {

    @TempDir
    Path root;

    @BeforeEach
    void createMavenProject() throws IOException {
        write("pom.xml", "<project/>");
        write("README.md", "# demo");
        write("src/main/java/com/phoenix/app/Application.java", "class Application {}");
        write("src/main/java/com/phoenix/app/model/User.java", "class User {}");
        write("src/main/resources/application.yml", "server.port: 8080");
        write("src/test/java/com/phoenix/app/ApplicationTest.java", "class ApplicationTest {}");
        write("target/classes/Application.class", "");
        write(".git/HEAD", "ref: refs/heads/main");
    }

    @Test
    void detectsMaven() {
        assertThat(new Project(root).buildSystem()).isEqualTo(Project.BuildSystem.MAVEN);
    }

    @Test
    void showsFoldersFirstAndHidesBuildOutput() {
        List<String> top = labels(new Project(root).rootNode().children());

        assertThat(top).containsExactly("src", "pom.xml", "README.md");
    }

    @Test
    void marksSourceTestAndResourceRoots() {
        ProjectNode src = new Project(root).rootNode().children().getFirst();
        ProjectNode main = src.children().getFirst();

        assertThat(main.children()).extracting(ProjectNode::label, ProjectNode::role)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("java", ProjectNode.Role.SOURCE_ROOT),
                        org.assertj.core.groups.Tuple.tuple("resources", ProjectNode.Role.RESOURCES_ROOT));
        assertThat(src.children().get(1).children().getFirst().role()).isEqualTo(ProjectNode.Role.TEST_ROOT);
    }

    @Test
    void compactsMiddlePackages() {
        ProjectNode javaRoot = new Project(root).rootNode().children().getFirst().children().getFirst().children().getFirst();

        ProjectNode pkg = javaRoot.children().getFirst();

        assertThat(pkg.label()).isEqualTo("com.phoenix.app");
        assertThat(pkg.role()).isEqualTo(ProjectNode.Role.PACKAGE);
        assertThat(labels(pkg.children())).containsExactly("model", "Application.java");
    }

    @Test
    void indexesOpenableFilesOnly() {
        List<Path> files = new Project(root).files();

        assertThat(files).extracting(Path::toString)
                .contains("pom.xml", "src/main/java/com/phoenix/app/Application.java")
                .noneMatch(p -> p.startsWith("target") || p.startsWith(".git"));
    }

    @Test
    void recognisesFileKinds() {
        assertThat(FileKind.of("pom.xml")).isEqualTo(FileKind.MAVEN_POM);
        assertThat(FileKind.of("application-dev.yml")).isEqualTo(FileKind.SPRING_CONFIG);
        assertThat(FileKind.of("logback.xml")).isEqualTo(FileKind.XML);
        assertThat(FileKind.of("Main.java")).isEqualTo(FileKind.JAVA);
        assertThat(FileKind.of("build.gradle.kts")).isEqualTo(FileKind.GRADLE_BUILD);
    }

    private void write(String relative, String text) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private static List<String> labels(List<ProjectNode> nodes) {
        return nodes.stream().map(ProjectNode::label).toList();
    }
}
