package am.ayb;

import am.ayb.core.lang.LanguageService;
import am.ayb.core.project.Project;
import am.ayb.lsp.AybDirectories;
import am.ayb.lsp.JdtlsDistribution;
import am.ayb.lsp.JdtlsLanguageService;
import am.ayb.tui.AybTerminal;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

@Command(name = "ayb", mixinStandardHelpOptions = true, version = "ayb 0.1.0",
        description = "A Java IDE for the terminal.")
public final class Main implements Callable<Integer> {

    @Parameters(index = "0", arity = "0..1", paramLabel = "PROJECT", description = "Project folder to open (default: current folder).")
    private Path projectFolder = Path.of(".");

    @Parameters(index = "1..*", paramLabel = "FILE", description = "Files to open, relative to the project or absolute.")
    private java.util.List<Path> files = java.util.List.of();

    @Option(names = "--no-java-server", description = "Open without starting the Java language server.")
    private boolean noJavaServer;

    @Override
    public Integer call() throws Exception {
        Path root = projectFolder.toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            System.err.println("ayb: " + root + " is not a folder");
            return 2;
        }
        AybDirectories directories = AybDirectories.forCurrentUser();
        Logging.configure(directories.logs());

        Project project = new Project(root);
        try (LanguageService language = noJavaServer ? new OfflineLanguageService() : new JdtlsLanguageService(root, directories, JdtlsDistribution.PINNED)) {
            language.start();
            AybTerminal.run(project, language, files.stream().map(f -> root.resolve(f).normalize()).toList());
        }
        return 0;
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new Main()).execute(args));
    }
}
