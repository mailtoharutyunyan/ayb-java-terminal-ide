package am.ayb.core.lang;

import java.nio.file.Path;
import java.util.List;

/**
 * What the language server says a class needs to run: its working folder and runtime
 * class and module paths. {@code compiledWithErrors} is true when some file in the project
 * failed to compile; classes that did compile can still run.
 */
public record RunTarget(Path workingDirectory, List<String> classpath, List<String> modulepath, boolean compiledWithErrors) {
}
