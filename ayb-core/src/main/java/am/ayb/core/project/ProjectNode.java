package am.ayb.core.project;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One row of the project tree. Children are read from disk the first time they are asked for.
 *
 * <p>Inside a source root, a chain of packages that only contain one sub-package is shown
 * as a single node — {@code com.phoenix.app} instead of three nested folders.
 */
public final class ProjectNode {

    public enum Role { PROJECT_ROOT, FOLDER, PACKAGE, SOURCE_ROOT, TEST_ROOT, RESOURCES_ROOT, TEST_RESOURCES_ROOT, FILE }

    private final Path path;
    private final String label;
    private final Role role;
    private final Project project;
    private List<ProjectNode> children;

    ProjectNode(Path path, String label, Role role, Project project) {
        this.path = path;
        this.label = label;
        this.role = role;
        this.project = project;
    }

    public Path path() {
        return path;
    }

    public String label() {
        return label;
    }

    public Role role() {
        return role;
    }

    public boolean isDirectory() {
        return role != Role.FILE;
    }

    public FileKind fileKind() {
        return role == Role.FILE ? FileKind.of(path.getFileName().toString()) : FileKind.OTHER;
    }

    public List<ProjectNode> children() {
        if (children == null) {
            children = isDirectory() ? loadChildren() : List.of();
        }
        return children;
    }

    /** Forgets cached children so the next {@link #children()} call re-reads the folder. */
    public void refresh() {
        children = null;
    }

    private List<ProjectNode> loadChildren() {
        List<ProjectNode> nodes = new ArrayList<>();
        for (Path child : project.visibleChildren(path)) {
            if (!Files.isDirectory(child)) {
                nodes.add(new ProjectNode(child, child.getFileName().toString(), Role.FILE, project));
                continue;
            }
            Role childRole = project.roleOf(child);
            boolean inSources = project.sourceRootOf(path).isPresent() && childRole == Role.FOLDER;
            if (!inSources) {
                nodes.add(new ProjectNode(child, child.getFileName().toString(), childRole, project));
                continue;
            }
            // Compact middle packages: follow single-folder chains and join their names with dots.
            Path end = child;
            StringBuilder name = new StringBuilder(child.getFileName().toString());
            while (true) {
                List<Path> inside = project.visibleChildren(end);
                if (inside.size() != 1 || !Files.isDirectory(inside.getFirst())) {
                    break;
                }
                end = inside.getFirst();
                name.append('.').append(end.getFileName());
            }
            nodes.add(new ProjectNode(end, name.toString(), Role.PACKAGE, project));
        }
        return nodes;
    }

    @Override
    public String toString() {
        return label;
    }
}
