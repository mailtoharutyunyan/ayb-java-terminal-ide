package am.ayb.core.project;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** A project folder on disk: how it is built, where its sources live and which files it contains. */
public final class Project {

    public enum BuildSystem { MAVEN, GRADLE, NONE }

    /** Folders that are build output, tool state or dependencies — never shown and never indexed. */
    private static final Set<String> IGNORED = Set.of(
            ".git", ".idea", ".gradle", ".settings", ".vscode", "target", "build", "out",
            "node_modules", ".DS_Store", ".classpath", ".project", ".factorypath");

    private static final int MAX_INDEXED_FILES = 50_000;

    private final Path root;
    private final BuildSystem buildSystem;

    public Project(Path root) {
        this.root = root.toAbsolutePath().normalize();
        this.buildSystem = detectBuildSystem(this.root);
    }

    public Path root() {
        return root;
    }

    public String name() {
        return root.getFileName() == null ? root.toString() : root.getFileName().toString();
    }

    public BuildSystem buildSystem() {
        return buildSystem;
    }

    public ProjectNode rootNode() {
        return new ProjectNode(root, name(), ProjectNode.Role.PROJECT_ROOT, this);
    }

    /** Every file a user could open, relative paths sorted, for the "go to file" search. */
    public List<Path> files() {
        List<Path> files = new ArrayList<>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    return !dir.equals(root) && isIgnored(dir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (!isIgnored(file)) {
                        files.add(root.relativize(file));
                    }
                    return files.size() >= MAX_INDEXED_FILES ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot index " + root, e);
        }
        files.sort(Comparator.comparing(Path::toString));
        return files;
    }

    boolean isIgnored(Path path) {
        String name = path.getFileName().toString();
        return IGNORED.contains(name) || name.endsWith(".iml") || name.equals(".ayb");
    }

    /** Children of a folder that the tree shows: folders first, then files, both alphabetically. */
    List<Path> visibleChildren(Path directory) {
        try (Stream<Path> children = Files.list(directory)) {
            return children
                    .filter(p -> !isIgnored(p))
                    .sorted(Comparator.<Path, Boolean>comparing(p -> !Files.isDirectory(p))
                            .thenComparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** The role a folder plays: a Java source root, a test root, resources, or a plain folder. */
    ProjectNode.Role roleOf(Path directory) {
        Path relative = root.relativize(directory);
        String path = relative.toString().replace('\\', '/');
        if (path.endsWith("src/main/java") || path.endsWith("src/main/kotlin") || path.equals("src")) {
            return path.equals("src") && buildSystem != BuildSystem.NONE ? ProjectNode.Role.FOLDER : ProjectNode.Role.SOURCE_ROOT;
        }
        if (path.endsWith("src/test/java") || path.endsWith("src/test/kotlin")) {
            return ProjectNode.Role.TEST_ROOT;
        }
        if (path.endsWith("src/main/resources")) {
            return ProjectNode.Role.RESOURCES_ROOT;
        }
        if (path.endsWith("src/test/resources")) {
            return ProjectNode.Role.TEST_RESOURCES_ROOT;
        }
        return ProjectNode.Role.FOLDER;
    }

    /** The source root that contains a path, if any — package folders under it get dotted names. */
    Optional<Path> sourceRootOf(Path path) {
        for (Path p = path; p != null && p.startsWith(root); p = p.getParent()) {
            ProjectNode.Role role = Files.isDirectory(p) ? roleOf(p) : ProjectNode.Role.FOLDER;
            if (role == ProjectNode.Role.SOURCE_ROOT || role == ProjectNode.Role.TEST_ROOT) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    private static BuildSystem detectBuildSystem(Path root) {
        if (Files.isRegularFile(root.resolve("pom.xml"))) {
            return BuildSystem.MAVEN;
        }
        if (Stream.of("build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts").anyMatch(f -> Files.isRegularFile(root.resolve(f)))) {
            return BuildSystem.GRADLE;
        }
        return BuildSystem.NONE;
    }
}
