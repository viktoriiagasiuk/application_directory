package com.example.directory.member;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class MemberService {

    public static final int MIN_PASSWORD_LENGTH = 10;
    public static final int MAX_PASSWORD_LENGTH = 64; // BCrypt only uses the first 72 bytes

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9._@+-]{3,100}$");
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");

    private final MemberRepository members;
    private final MemberPhotoRepository photos;
    private final PhotoProcessor photoProcessor;
    private final PasswordGenerator passwordGenerator;
    private final PasswordEncoder passwordEncoder;

    public MemberService(MemberRepository members, MemberPhotoRepository photos, PhotoProcessor photoProcessor,
                         PasswordGenerator passwordGenerator, PasswordEncoder passwordEncoder) {
        this.members = members;
        this.photos = photos;
        this.photoProcessor = photoProcessor;
        this.passwordGenerator = passwordGenerator;
        this.passwordEncoder = passwordEncoder;
    }

    public record Created(Member member, String temporaryPassword) {
    }

    // ---------- Reading ----------

    /** Everyone whose first or last name contains {@code query} (ignoring case and accents), sorted A–Z by last name. */
    @Transactional(readOnly = true)
    public List<Member> search(String query) {
        String needle = normalize(query == null ? "" : query);
        Collator collator = Collator.getInstance(Locale.ENGLISH);
        collator.setStrength(Collator.SECONDARY); // ignore upper/lower case, keep accents as a tie-breaker
        Comparator<Member> alphabetical = Comparator
                .comparing(Member::getLastName, collator)
                .thenComparing(Member::getFirstName, collator)
                .thenComparing(Member::getId);
        return members.findAll().stream()
                .filter(m -> needle.isEmpty() || normalize(m.getFullName()).contains(needle)
                        || normalize(m.getLastName() + " " + m.getFirstName()).contains(needle))
                .sorted(alphabetical)
                .toList();
    }

    /** Groups an already-sorted list under the first letter of each last name (A, B, … and # for others). */
    public static Map<String, List<Member>> groupByLetter(List<Member> sorted) {
        Map<String, List<Member>> groups = new LinkedHashMap<>();
        for (Member m : sorted) {
            String n = normalize(m.getLastName()).toUpperCase(Locale.ROOT);
            String letter = !n.isEmpty() && n.charAt(0) >= 'A' && n.charAt(0) <= 'Z' ? n.substring(0, 1) : "#";
            groups.computeIfAbsent(letter, k -> new ArrayList<>()).add(m);
        }
        return groups;
    }

    /** Lower-case, accents removed, whitespace collapsed: "  José  ÁLVAREZ" → "jose alvarez". */
    static String normalize(String s) {
        String noAccents = DIACRITICS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("");
        return noAccents.toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ");
    }

    @Transactional(readOnly = true)
    public Optional<Member> find(long id) {
        return members.findById(id);
    }

    @Transactional(readOnly = true)
    public Optional<Member> findByUsername(String username) {
        return members.findByUsername(username);
    }

    @Transactional(readOnly = true)
    public Optional<byte[]> photo(long memberId) {
        return photos.findById(memberId).map(MemberPhoto::getJpeg);
    }

    // ---------- Admin actions ----------

    @Transactional
    public Created create(NewMember data, byte[] photoOrNull) {
        if (isBlank(data.firstName()) || isBlank(data.lastName())) {
            throw new MemberException("First and last name are required.");
        }
        if (isBlank(data.email()) || !EMAIL.matcher(data.email().strip()).matches()) {
            throw new MemberException("A valid email address is required.");
        }
        String email = data.email().strip().toLowerCase(Locale.ROOT);
        String username = isBlank(data.username()) ? email : data.username().strip().toLowerCase(Locale.ROOT);
        if (!USERNAME.matcher(username).matches()) {
            throw new MemberException("Username must be 3–100 characters: letters, digits, . _ - + @");
        }
        if (members.existsByEmail(email)) {
            throw new MemberException("Someone with the email " + email + " is already in the directory.");
        }
        if (members.existsByUsername(username) || members.findByEmail(username).isPresent()) {
            throw new MemberException("The username " + username + " is already taken.");
        }
        byte[] jpeg = photoOrNull == null || photoOrNull.length == 0 ? null : photoProcessor.toSquareJpeg(photoOrNull);

        Member member = new Member(data.firstName(), data.lastName(), data.birthDate(), data.phone(),
                email, username, data.role() == null ? Role.USER : data.role());
        String temporary = passwordGenerator.temporaryPassword();
        member.setPassword(passwordEncoder.encode(temporary), true);
        if (jpeg != null) {
            member.photoChanged();
        }
        member = members.save(member);
        if (jpeg != null) {
            photos.save(new MemberPhoto(member.getId(), jpeg));
        }
        return new Created(member, temporary);
    }

    @Transactional
    public void delete(long id, String actingUsername) {
        Member member = members.findById(id).orElseThrow(() -> new MemberException("That person no longer exists."));
        if (member.getUsername().equals(actingUsername)) {
            throw new MemberException("You can't delete your own account.");
        }
        if (member.isAdmin() && members.countByRole(Role.ADMIN) <= 1) {
            throw new MemberException("You can't delete the last administrator.");
        }
        photos.deleteById(id);
        members.delete(member);
    }

    /** Gives the member a new temporary password (e.g. they forgot theirs). Returns it so the admin can pass it on. */
    @Transactional
    public String resetPassword(long id) {
        Member member = members.findById(id).orElseThrow(() -> new MemberException("That person no longer exists."));
        String temporary = passwordGenerator.temporaryPassword();
        member.setPassword(passwordEncoder.encode(temporary), true);
        return temporary;
    }

    /**
     * Re-import of someone already in the directory: refresh name, birth date and phone.
     * Never changes the username or password. Role can only be raised to ADMIN, never lowered,
     * so an import can't accidentally lock the administrators out.
     *
     * @return true if anything changed
     */
    @Transactional
    public boolean updateFromImport(String email, NewMember data) {
        Member member = members.findByEmail(email.strip().toLowerCase(Locale.ROOT)).orElseThrow();
        boolean changed = member.updateDetails(data.firstName(), data.lastName(), data.birthDate(), data.phone());
        if (data.role() == Role.ADMIN && !member.isAdmin()) {
            member.setRole(Role.ADMIN);
            changed = true;
        }
        return changed;
    }

    /** Adds or replaces a member's photo. */
    @Transactional
    public void setPhoto(long id, byte[] photo) {
        Member member = members.findById(id).orElseThrow(() -> new MemberException("That person no longer exists."));
        if (photo == null || photo.length == 0) {
            throw new MemberException("Choose a photo to upload.");
        }
        byte[] jpeg = photoProcessor.toSquareJpeg(photo);
        photos.save(new MemberPhoto(id, jpeg));
        member.photoChanged();
    }

    @Transactional(readOnly = true)
    public Optional<Member> findByEmail(String email) {
        return members.findByEmail(email.strip().toLowerCase(Locale.ROOT));
    }

    /**
     * Makes sure the directory has at least one administrator, so a fresh server can be signed into.
     * If the email already belongs to a member, they become an admin; otherwise a new admin account is created
     * with the given password, which must be changed at first sign-in.
     *
     * @return a description of what happened, or empty if an admin already existed
     */
    @Transactional
    public Optional<String> ensureAdmin(String email, String password, String firstName, String lastName) {
        if (members.countByRole(Role.ADMIN) > 0) {
            return Optional.empty();
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        Optional<Member> existing = members.findByEmail(normalized);
        if (existing.isPresent()) {
            existing.get().setRole(Role.ADMIN);
            return Optional.of(normalized + " is now an administrator.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        Created created = create(new NewMember(firstName, lastName, null, null, normalized, "", Role.ADMIN), null);
        created.member().setPassword(passwordEncoder.encode(password), true);
        return Optional.of("Created administrator " + normalized + ".");
    }

    // ---------- The member's own account ----------

    @Transactional
    public void changePassword(String username, String current, String newPassword, String confirmation) {
        Member member = members.findByUsername(username).orElseThrow();
        if (current == null || !passwordEncoder.matches(current, member.getPasswordHash())) {
            throw new MemberException("Your current password is not correct.");
        }
        if (newPassword == null || newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new MemberException("The new password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (newPassword.length() > MAX_PASSWORD_LENGTH) {
            throw new MemberException("The new password must be at most " + MAX_PASSWORD_LENGTH + " characters.");
        }
        if (!newPassword.equals(confirmation)) {
            throw new MemberException("The two new passwords don't match.");
        }
        if (newPassword.equals(current)) {
            throw new MemberException("Choose a password different from the temporary one.");
        }
        if (newPassword.equalsIgnoreCase(member.getUsername()) || newPassword.equalsIgnoreCase(member.getEmail())) {
            throw new MemberException("The password can't be your username or email.");
        }
        member.setPassword(passwordEncoder.encode(newPassword), false);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
