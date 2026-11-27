package scheduler.testing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Source scans: TC-ARCH-01 (layer rules, DES-01 §3), TC-ARCH-02 (platform allow and deny lists, DES-01 §3.1) and
 * TC-ARCH-03 (NFR-MNT-02 markers). Comments, string literals and character literals are blanked before the
 * dependency scans, so text that merely mentions a package is never taken for a dependency.
 */
public final class ArchitectureTest implements TestSuite {

    /** One referenced type or package, from an import or a fully qualified name. */
    record Reference(String file, int line, String name) {
    }

    /** A layer's denied references and the exceptions to those denials (DES-01 §3 and §3.1). */
    private record LayerRule(String layer, List<String> denied, List<String> exceptions) {
    }

    // After blanking, the keyword "import" can only start an import declaration, wherever it is on the line.
    private static final Pattern IMPORT =
            Pattern.compile("\\bimport\\s+(?:static\\s+)?([A-Za-z_][\\w.]*?)(?:\\.\\*)?\\s*;");
    private static final Pattern PLATFORM_NAME =
            Pattern.compile("\\b((?:java|javax|jdk|sun|scheduler)(?:\\.[a-z_][a-z0-9_]*)*)\\.([A-Z]\\w*)");
    // Third-party names need at least one subpackage, so a variable such as net.Total is not taken for a package.
    private static final Pattern THIRD_PARTY_NAME =
            Pattern.compile("\\b((?:com|org|net)(?:\\.[a-z_][a-z0-9_]*)+)\\.([A-Z]\\w*)");
    private static final Pattern SPACED_DOT = Pattern.compile("[ \\t]*\\.[ \\t]*");
    /** Layers that already contain classes; scanning an empty folder would make TC-ARCH-01 pass vacuously. */
    private static final List<String> REQUIRED_LAYERS = List.of("model", "engine", "controller");

    private static final List<LayerRule> LAYER_RULES = List.of(
            new LayerRule("model", List.of("scheduler.engine", "scheduler.controller", "scheduler.storage",
                    "scheduler.ui", "javax.swing", "java.awt", "java.io", "java.nio"), List.of()),
            new LayerRule("engine", List.of("scheduler.controller", "scheduler.storage", "scheduler.ui",
                    "javax.swing", "java.awt", "java.io", "java.nio.file"), List.of()),
            new LayerRule("storage", List.of("scheduler.controller", "scheduler.ui", "scheduler.engine",
                    "javax.swing", "java.awt"), List.of("scheduler.engine.ScenarioValidator")),
            new LayerRule("controller", List.of("scheduler.ui", "javax.swing", "java.awt", "java.io",
                    "java.nio.file", "java.nio.channels"), List.of("java.nio.file.Path")));

    /** DES-01 §3.1 allow-list; an entry covers its subpackages (CR-03). */
    private static final List<String> ALLOWED = List.of("java.lang", "java.util", "java.time", "java.math",
            "java.nio.file", "java.nio.charset", "java.nio.channels", "java.io", "java.awt", "javax.swing",
            "scheduler");
    private static final List<String> DENIED = List.of("java.sql", "javax.sql", "java.net", "java.rmi",
            "javax.naming", "javax.script", "javax.management", "jdk", "sun", "com.sun");
    private static final List<String> GENERATED_DIRECTORIES = List.of("build", "dist", "data", ".git");

    @Override
    public String name() {
        return "ArchitectureTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-ARCH-01 model, engine, storage and controller follow the DES-01 section 3 layer rules",
                        ArchitectureTest::layerRules),
                new Test("TC-ARCH-02 src and test imports are on the DES-01 section 3.1 allow-list; no JAR files",
                        ArchitectureTest::platformRules),
                new Test("TC-ARCH-03 src and test contain neither NFR-MNT-02 marker", ArchitectureTest::markers),
                new Test("UNIT arch-scanner: a javax.swing import in a model file is reported",
                        ArchitectureTest::scannerReportsSwingImport),
                new Test("UNIT arch-scanner: a fully qualified java.awt.Color in an engine file is reported",
                        ArchitectureTest::scannerReportsQualifiedName),
                new Test("UNIT arch-scanner: package names inside comments, strings and characters are ignored",
                        ArchitectureTest::scannerIgnoresCommentsAndLiterals),
                new Test("UNIT arch-scanner: static, wildcard, same-line and spaced imports are reported",
                        ArchitectureTest::scannerImportForms),
                new Test("UNIT arch-scanner: text blocks, '\\'' and variables such as net.Total are not dependencies",
                        ArchitectureTest::scannerTextBlocksAndCharacters),
                new Test("UNIT arch-scanner: storage may use only ScenarioValidator from the engine",
                        ArchitectureTest::scannerStorageException),
                new Test("UNIT arch-scanner: java.sql and third-party packages are outside the allow-list",
                        ArchitectureTest::scannerPlatformLists));
    }

    // ----- TC cases -----

    private static void layerRules() {
        Path root = projectRoot();
        List<String> violations = new ArrayList<>();
        for (LayerRule rule : LAYER_RULES) {
            List<Path> files = javaFiles(root.resolve("src/scheduler").resolve(rule.layer()));
            // The storage layer is accepted while it has no classes yet (DEL-05 Phase C adds them).
            if (files.isEmpty() && REQUIRED_LAYERS.contains(rule.layer())) {
                violations.add("no source files found in src/scheduler/" + rule.layer());
            }
            for (Path file : files) {
                String relative = root.relativize(file).toString();
                violations.addAll(layerViolations(rule.layer(), references(relative, read(file))));
            }
        }
        Check.isTrue(violations.isEmpty(), "layer violations: " + violations);
    }

    private static void platformRules() {
        Path root = projectRoot();
        List<String> violations = new ArrayList<>();
        for (String folder : List.of("src", "test")) {
            List<Path> files = javaFiles(root.resolve(folder));
            if (files.isEmpty()) {
                violations.add("no source files found in " + folder);
            }
            for (Path file : files) {
                violations.addAll(platformViolations(references(root.relativize(file).toString(), read(file))));
            }
        }
        List<String> jars = jarFiles(root);
        Check.isTrue(violations.isEmpty(), "platform violations: " + violations);
        Check.isTrue(jars.isEmpty(), "dependency JAR files found: " + jars);
    }

    private static void markers() {
        // Built at run time so that this file never contains the markers it searches for.
        List<String> markers = List.of("TO" + "DO", "FIX" + "ME");
        Path root = projectRoot();
        List<String> found = new ArrayList<>();
        for (String folder : List.of("src", "test")) {
            for (Path file : javaFiles(root.resolve(folder))) {
                String text = read(file);
                for (String marker : markers) {
                    if (text.contains(marker)) {
                        found.add(root.relativize(file) + " contains " + marker);
                    }
                }
            }
        }
        Check.isTrue(found.isEmpty(), "markers found: " + found);
    }

    // ----- Scanner self-checks on synthetic sources -----

    private static void scannerReportsSwingImport() {
        String source = "package scheduler.model;\nimport javax.swing.JPanel;\nclass X { }\n";
        List<String> violations = layerViolations("model", references("X.java", source));
        Check.equal(1, violations.size(), "violations for a Swing import in model: " + violations);
        Check.isTrue(violations.get(0).contains("X.java:2"), "the violation names the file and line");
    }

    private static void scannerReportsQualifiedName() {
        String source = "package scheduler.engine;\nclass X {\n    java.awt.Color colour;\n}\n";
        List<String> violations = layerViolations("engine", references("X.java", source));
        Check.equal(1, violations.size(), "violations for a qualified AWT type in engine: " + violations);
        Check.isTrue(violations.get(0).contains("java.awt.Color"), "the violation names the type");
    }

    private static void scannerIgnoresCommentsAndLiterals() {
        String source = "package scheduler.model;\n"
                + "// import javax.swing.JPanel;\n"
                + "/* java.sql.Connection and java.awt.Color */\n"
                + "/** Uses {@link java.net.URL}. */\n"
                + "class X {\n"
                + "    String a = \"import java.net.URL; \\\" java.awt.Point\";\n"
                + "    char q = '\"';\n"
                + "    String b = \"javax.swing.JFrame\";\n"
                + "}\n";
        List<Reference> found = references("X.java", source);
        Check.isTrue(found.isEmpty(), "references found in comments or literals: " + found);
    }

    private static void scannerImportForms() {
        String source = "package scheduler.model;\n"
                + "import static java.util.Objects.requireNonNull; import javax.swing.JPanel;\n"
                + "import java.awt.*;\n"
                + "import javax . swing . JFrame;\n"
                + "class X { }\n";
        List<String> violations = layerViolations("model", references("X.java", source));
        Check.equal(3, violations.size(), "same-line, wildcard and spaced imports are reported: " + violations);
        Check.isTrue(violations.get(0).contains("X.java:2 model must not use javax.swing.JPanel"), "same-line import");
        Check.isTrue(violations.get(1).contains("X.java:3 model must not use java.awt"), "wildcard import");
        Check.isTrue(violations.get(2).contains("X.java:4 model must not use javax.swing.JFrame"), "spaced import");
        String staticImport = "import static java.sql.DriverManager.getConnection;\nclass X { }\n";
        List<String> platform = platformViolations(references("X.java", staticImport));
        // The static import yields two references, the member and its type; both are on the deny-list.
        Check.isTrue(!platform.isEmpty() && platform.stream().allMatch(v -> v.contains("java.sql.DriverManager")),
                "a static import is reported: " + platform);
    }

    private static void scannerTextBlocksAndCharacters() {
        String source = "package scheduler.model;\n"
                + "class X {\n"
                + "    String t = \"\"\"\n"
                + "        import javax.swing.JPanel;\n"
                + "        java.awt.Color\n"
                + "        \"\"\";\n"
                + "    char c = '\\'';\n"
                + "    String u = \"java.sql.Connection\";\n"
                + "    int v = net.Total + org.Name;\n"
                + "}\n";
        List<Reference> found = references("X.java", source);
        Check.isTrue(found.isEmpty(), "nothing is found in text blocks, characters or plain variables: " + found);
    }

    private static void scannerStorageException() {
        String allowed = "package scheduler.storage;\nimport scheduler.engine.ScenarioValidator;\nclass X { }\n";
        String denied = "package scheduler.storage;\nimport scheduler.engine.SchedulerEngine;\nclass X { }\n";
        Check.isTrue(layerViolations("storage", references("X.java", allowed)).isEmpty(),
                "storage may import ScenarioValidator");
        Check.equal(1, layerViolations("storage", references("X.java", denied)).size(),
                "storage must not import other engine classes");
    }

    private static void scannerPlatformLists() {
        String source = "import java.sql.Connection;\nimport org.junit.Test;\nimport java.util.List;\n"
                + "import java.time.format.DateTimeFormatter;\nimport java.math.BigDecimal;\nclass X { }\n";
        List<String> violations = platformViolations(references("X.java", source));
        Check.equal(2, violations.size(), "java.sql and org.junit are reported, nothing else: " + violations);
    }

    // ----- Scanner -----

    /** Blanks comments, string literals, text blocks and character literals, keeping line breaks. */
    static String stripCommentsAndLiterals(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        while (i < source.length()) {
            if (source.startsWith("//", i)) {
                int end = source.indexOf('\n', i);
                i = blank(source, out, i, end < 0 ? source.length() : end);
            } else if (source.startsWith("/*", i)) {
                int end = source.indexOf("*/", i + 2);
                i = blank(source, out, i, end < 0 ? source.length() : end + 2);
            } else if (source.startsWith("\"\"\"", i)) {
                int end = source.indexOf("\"\"\"", i + 3);
                i = blank(source, out, i, end < 0 ? source.length() : end + 3);
            } else if (source.charAt(i) == '"' || source.charAt(i) == '\'') {
                i = blank(source, out, i, endOfLiteral(source, i));
            } else {
                out.append(source.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    static List<Reference> references(String file, String source) {
        // Java allows spaces around dots ("javax . swing"); removing them (not line breaks) keeps line numbers.
        String code = SPACED_DOT.matcher(stripCommentsAndLiterals(source)).replaceAll(".");
        List<Reference> found = new ArrayList<>();
        Matcher imports = IMPORT.matcher(code);
        while (imports.find()) {
            found.add(new Reference(file, lineOf(code, imports.start(1)), imports.group(1)));
        }
        for (Pattern pattern : List.of(PLATFORM_NAME, THIRD_PARTY_NAME)) {
            Matcher qualified = pattern.matcher(code);
            while (qualified.find()) {
                String name = qualified.group(1) + "." + qualified.group(2);
                found.add(new Reference(file, lineOf(code, qualified.start()), name));
            }
        }
        return found;
    }

    static List<String> layerViolations(String layer, List<Reference> references) {
        LayerRule rule = LAYER_RULES.stream().filter(r -> r.layer().equals(layer)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown layer: " + layer));
        return references.stream()
                .filter(ref -> matchesAny(ref.name(), rule.denied()) && !matchesAny(ref.name(), rule.exceptions()))
                .map(ref -> ref.file() + ":" + ref.line() + " " + layer + " must not use " + ref.name())
                .distinct()
                .collect(Collectors.toList());
    }

    static List<String> platformViolations(List<Reference> references) {
        return references.stream()
                .filter(ref -> matchesAny(ref.name(), DENIED) || !matchesAny(ref.name(), ALLOWED))
                .map(ref -> ref.file() + ":" + ref.line() + " " + ref.name() + " is not an allowed platform package")
                .distinct()
                .collect(Collectors.toList());
    }

    private static boolean matchesAny(String name, List<String> prefixes) {
        for (String prefix : prefixes) {
            if (name.equals(prefix) || name.startsWith(prefix + ".")) {
                return true;
            }
        }
        return false;
    }

    private static int endOfLiteral(String source, int start) {
        char quote = source.charAt(start);
        int i = start + 1;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == quote) {
                return i + 1;
            } else if (c == '\n') {
                return i;
            } else {
                i++;
            }
        }
        return source.length();
    }

    private static int blank(String source, StringBuilder out, int start, int end) {
        int stop = Math.min(end, source.length());
        for (int i = start; i < stop; i++) {
            out.append(source.charAt(i) == '\n' ? '\n' : ' ');
        }
        return stop;
    }

    private static int lineOf(String text, int index) {
        int line = 1;
        for (int i = 0; i < index; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    // ----- Files -----

    private static Path projectRoot() {
        Path root = Path.of("").toAbsolutePath();
        if (!Files.isDirectory(root.resolve("src/scheduler")) || !Files.isDirectory(root.resolve("test/scheduler"))) {
            throw new AssertionError("run the tests from the project root; src/scheduler and test/scheduler "
                    + "were not found under " + root);
        }
        return root;
    }

    private static List<Path> javaFiles(Path folder) {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            return paths.filter(p -> p.toString().endsWith(".java")).sorted().collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> jarFiles(Path root) {
        List<String> jars = new ArrayList<>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
                    boolean generated = dir.getParent() != null && dir.getParent().equals(root)
                            && GENERATED_DIRECTORIES.contains(dir.getFileName().toString());
                    return generated ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                        jars.add(root.relativize(file).toString());
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return jars;
    }
}
