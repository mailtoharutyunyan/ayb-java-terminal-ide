package am.ayb.core.project;

import java.util.Locale;

/** What a file is, judged by its name. The UI picks an icon and colour from this. */
public enum FileKind {
    JAVA, KOTLIN, GROOVY,
    MAVEN_POM, GRADLE_BUILD, SPRING_CONFIG,
    XML, YAML, PROPERTIES, JSON, MARKDOWN, HTML, CSS, JAVASCRIPT, TYPESCRIPT, PYTHON, SQL, SHELL,
    DOCKERFILE, GIT_CONFIG, IMAGE, ARCHIVE, TEXT, OTHER;

    public static FileKind of(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        if (name.equals("pom.xml")) {
            return MAVEN_POM;
        }
        if (name.equals("build.gradle") || name.equals("build.gradle.kts") || name.equals("settings.gradle")
                || name.equals("settings.gradle.kts")) {
            return GRADLE_BUILD;
        }
        if (name.matches("application(-[\\w.-]+)?\\.(ya?ml|properties)") || name.matches("bootstrap(-[\\w.-]+)?\\.(ya?ml|properties)")) {
            return SPRING_CONFIG;
        }
        if (name.equals("dockerfile") || name.startsWith("dockerfile.") || name.equals("compose.yaml") || name.equals("docker-compose.yml")) {
            return DOCKERFILE;
        }
        if (name.startsWith(".git")) {
            return GIT_CONFIG;
        }
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1);
        return switch (extension) {
            case "java" -> JAVA;
            case "kt", "kts" -> KOTLIN;
            case "groovy", "gradle" -> GROOVY;
            case "xml", "xsd", "wsdl" -> XML;
            case "yml", "yaml" -> YAML;
            case "properties", "env", "conf", "ini", "toml" -> PROPERTIES;
            case "json", "jsonc" -> JSON;
            case "md", "markdown", "adoc" -> MARKDOWN;
            case "html", "htm" -> HTML;
            case "css", "scss", "sass", "less" -> CSS;
            case "js", "mjs", "cjs", "jsx" -> JAVASCRIPT;
            case "ts", "tsx" -> TYPESCRIPT;
            case "py" -> PYTHON;
            case "sql" -> SQL;
            case "sh", "bash", "zsh", "cmd", "bat", "ps1" -> SHELL;
            case "png", "jpg", "jpeg", "gif", "svg", "webp", "ico" -> IMAGE;
            case "jar", "war", "zip", "tar", "gz", "tgz" -> ARCHIVE;
            case "txt", "log", "csv" -> TEXT;
            default -> name.equals("mvnw") || name.equals("gradlew") ? SHELL : OTHER;
        };
    }
}
