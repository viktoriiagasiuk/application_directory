package com.example.directory.importer;

import com.example.directory.member.MemberException;
import com.example.directory.member.MemberRepository;
import com.example.directory.member.MemberService;
import com.example.directory.member.NewMember;
import com.example.directory.member.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * One-time import of the member spreadsheet (saved as CSV).
 *
 * <p>Columns (header names are flexible, order doesn't matter):
 * <pre>firstName, lastName, birthDate, phone, email, username, role</pre>
 * Required: firstName, lastName, email. {@code username} defaults to the email.
 * {@code role} is USER (default) or ADMIN. Birth dates: 1990-05-31 or 5/31/1990.
 *
 * <p>Photos: put them in {@code app.import.photos}, named after the email, e.g. {@code ada@example.com.jpg}.
 *
 * <p>Writes everyone's temporary password to {@code app.import.passwords-out} so the admin can hand them out.
 * People whose email is already in the directory keep their account and password; their name, birth date
 * and phone are refreshed from the sheet. So re-running is safe, and is how you fix typos in bulk.
 */
@Component
public class MemberImporter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MemberImporter.class);
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("M/d/uuuu"));

    private final MemberService memberService;
    private final MemberRepository members;
    private final String csv;
    private final String photosDir;
    private final String passwordsOut;

    public MemberImporter(MemberService memberService, MemberRepository members,
                          @Value("${app.import.csv:}") String csv,
                          @Value("${app.import.photos:data/photos}") String photosDir,
                          @Value("${app.import.passwords-out:data/initial-passwords.csv}") String passwordsOut) {
        this.memberService = memberService;
        this.members = members;
        this.csv = csv;
        this.photosDir = photosDir;
        this.passwordsOut = passwordsOut;
    }

    /** One imported person's sign-in details, to be handed to them privately. */
    public record Credential(String firstName, String lastName, String email, String username, String temporaryPassword)
            implements java.io.Serializable {
    }

    /** {@code existing}: rows for people already in the directory (their details were refreshed). */
    public record Result(int imported, int existing, List<String> problems, List<Credential> credentials) {
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (csv == null || csv.isBlank()) {
            return;
        }
        Result r = importFile(Path.of(csv), Path.of(photosDir), Path.of(passwordsOut));
        log.info("Import finished: {} added, {} already present (details updated), {} problems.",
                r.imported(), r.existing(), r.problems().size());
        r.problems().forEach(p -> log.warn("Import problem: {}", p));
        if (r.imported() > 0) {
            log.info("Temporary passwords written to {} — hand them out privately, then delete that file.",
                    Path.of(passwordsOut).toAbsolutePath());
        }
    }

    /** Command-line import: CSV file + folder of photos; writes the temporary passwords to a file. */
    public Result importFile(Path csvFile, Path photos, Path passwordsFile) throws IOException {
        Map<String, Path> photoFiles = photoIndex(photos);
        Function<String, byte[]> photoForEmail = Files.isDirectory(photos) ? email -> {
            Path p = photoFiles.get(email);
            try {
                return p == null ? null : Files.readAllBytes(p);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        } : null;
        Result result = importCsv(Files.readString(csvFile, StandardCharsets.UTF_8), photoForEmail);
        if (!result.credentials().isEmpty()) {
            writePrivately(passwordsFile, credentialsCsv(result.credentials(), !Files.exists(passwordsFile)));
        }
        return result;
    }

    /**
     * Imports CSV text. {@code photoForEmail} returns the photo bytes for an email, or null;
     * pass null when photos will be uploaded separately (no "missing photo" warnings then).
     */
    public Result importCsv(String text, Function<String, byte[]> photoForEmail) {
        List<List<String>> rows = CsvParser.parse(text);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("The file is empty.");
        }
        Map<String, Integer> col = headerIndex(rows.getFirst());
        for (String required : List.of("firstname", "lastname", "email")) {
            if (!col.containsKey(required)) {
                throw new IllegalArgumentException("The spreadsheet needs a column named \"" + required
                        + "\". The first row has: " + String.join(", ", rows.getFirst()));
            }
        }

        List<String> problems = new ArrayList<>();
        List<Credential> credentials = new ArrayList<>();
        int existing = 0;

        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            int line = i + 1;
            if (row.stream().allMatch(String::isBlank)) {
                continue;
            }
            String email = get(row, col, "email").toLowerCase(Locale.ROOT);
            try {
                NewMember data = new NewMember(
                        get(row, col, "firstname"),
                        get(row, col, "lastname"),
                        parseDate(get(row, col, "birthdate")),
                        get(row, col, "phone"),
                        email,
                        get(row, col, "username"),
                        parseRole(get(row, col, "role")));
                if (!email.isEmpty() && members.existsByEmail(email)) {
                    memberService.updateFromImport(email, data);
                    existing++;
                    continue;
                }
                byte[] photo = photoForEmail == null ? null : photoForEmail.apply(email);
                MemberService.Created created;
                try {
                    created = memberService.create(data, photo);
                } catch (MemberException e) {
                    if (photo == null) {
                        throw e;
                    }
                    created = memberService.create(data, null); // bad photo shouldn't block the person
                    problems.add("line " + line + " (" + email + "): photo not used — " + e.getMessage());
                }
                credentials.add(new Credential(data.firstName().strip(), data.lastName().strip(),
                        created.member().getEmail(), created.member().getUsername(), created.temporaryPassword()));
                if (photoForEmail != null && photo == null) {
                    problems.add("line " + line + " (" + email + "): no photo found — added without one");
                }
            } catch (MemberException | DateTimeParseException | IllegalArgumentException e) {
                problems.add("line " + line + " (" + (email.isEmpty() ? "no email" : email) + "): " + e.getMessage());
            }
        }
        return new Result(credentials.size(), existing, problems, credentials);
    }

    /** The temporary passwords as CSV text (opens in Excel / Google Sheets). */
    public static List<String> credentialsCsv(List<Credential> credentials, boolean withHeader) {
        List<String> lines = new ArrayList<>();
        if (withHeader) {
            lines.add("firstName,lastName,email,username,temporaryPassword");
        }
        for (Credential c : credentials) {
            lines.add(String.join(",", csvCell(c.firstName()), csvCell(c.lastName()), csvCell(c.email()),
                    csvCell(c.username()), c.temporaryPassword()));
        }
        return lines;
    }

    /** Normalizes header names so "First Name", "first_name" and "firstName" all work. */
    private static Map<String, Integer> headerIndex(List<String> header) {
        Map<String, String> aliases = Map.ofEntries(
                Map.entry("firstname", "firstname"), Map.entry("name", "firstname"), Map.entry("givenname", "firstname"),
                Map.entry("lastname", "lastname"), Map.entry("surname", "lastname"), Map.entry("familyname", "lastname"),
                Map.entry("birthdate", "birthdate"), Map.entry("dateofbirth", "birthdate"), Map.entry("dob", "birthdate"),
                Map.entry("birthday", "birthdate"),
                Map.entry("phone", "phone"), Map.entry("phonenumber", "phone"), Map.entry("mobile", "phone"),
                Map.entry("email", "email"), Map.entry("emailaddress", "email"), Map.entry("mail", "email"),
                Map.entry("username", "username"), Map.entry("login", "username"),
                Map.entry("role", "role"), Map.entry("admin", "role"));
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String key = header.get(i).toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
            String canonical = aliases.get(key);
            if (canonical != null) {
                index.putIfAbsent(canonical, i);
            }
        }
        return index;
    }

    private static Map<String, Path> photoIndex(Path dir) throws IOException {
        Map<String, Path> index = new HashMap<>();
        if (!Files.isDirectory(dir)) {
            return index;
        }
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(Files::isRegularFile).forEach(p -> {
                String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                int dot = name.lastIndexOf('.');
                if (dot > 0 && Set.of("jpg", "jpeg", "png").contains(name.substring(dot + 1))) {
                    index.put(name.substring(0, dot), p);
                }
            });
        }
        return index;
    }

    private static String get(List<String> row, Map<String, Integer> col, String name) {
        Integer i = col.get(name);
        return i == null || i >= row.size() ? "" : row.get(i).strip();
    }

    static LocalDate parseDate(String s) {
        if (s.isBlank()) {
            return null;
        }
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                return LocalDate.parse(s, f);
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        throw new IllegalArgumentException("birth date '" + s + "' must look like 1990-05-31 or 5/31/1990");
    }

    private static Role parseRole(String s) {
        String v = s.strip().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "admin", "administrator", "yes", "true", "y", "x" -> Role.ADMIN;
            case "", "user", "member", "no", "false", "n" -> Role.USER;
            default -> throw new IllegalArgumentException("role '" + s + "' must be USER or ADMIN");
        };
    }

    private static String csvCell(String s) {
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s; // stop Excel from treating the cell as a formula
        }
        return s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")
                ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private static void writePrivately(Path file, List<String> lines) throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.write(file, lines, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException ignored) {
            // Windows — no POSIX permissions
        }
    }
}
