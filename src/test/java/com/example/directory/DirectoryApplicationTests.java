package com.example.directory;

import com.example.directory.importer.MemberImporter;
import com.example.directory.member.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DirectoryApplicationTests {

    @Autowired MockMvc mvc;
    @Autowired MemberService memberService;
    @Autowired MemberRepository members;
    @Autowired MemberPhotoRepository photos;
    @Autowired MemberImporter importer;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    String alanTemporaryPassword;

    @BeforeEach
    void setUp() {
        photos.deleteAll();
        members.deleteAll();
        add("Ada", "Lovelace", "ada@example.com", "ada", Role.ADMIN);
        alanTemporaryPassword = add("Alan", "Turing", "alan@example.com", "alan", Role.USER).temporaryPassword();
        add("Grace", "Hopper", "grace@example.com", "", Role.USER);
        add("José", "Álvarez", "jose@example.com", "", Role.USER);
        add("anna", "de la Cruz", "anna@example.com", "", Role.USER);
        // Everyone except Alan has already chosen their own password.
        for (String u : List.of("ada", "grace@example.com", "jose@example.com", "anna@example.com")) {
            Member m = members.findByUsername(u).orElseThrow();
            m.setPassword(passwordEncoder.encode("correct horse battery"), false);
            members.save(m);
        }
    }

    private MemberService.Created add(String first, String last, String email, String username, Role role) {
        return memberService.create(new NewMember(first, last, LocalDate.of(1990, 1, 1), "206-555-0100",
                email, username, role), null);
    }

    // ---------- Privacy ----------

    @Test
    void strangersOnlySeeTheLoginPage() throws Exception {
        mvc.perform(get("/members")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        long id = members.findByUsername("ada").orElseThrow().getId();
        mvc.perform(get("/members/" + id)).andExpect(status().is3xxRedirection());
        mvc.perform(get("/members/" + id + "/photo")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"));
    }

    @Test
    void peopleNotInTheListCannotSignIn() throws Exception {
        mvc.perform(formLogin().user("stranger@example.com").password("correct horse battery"))
                .andExpect(unauthenticated());
    }

    @Test
    void membersCanSignInWithUsernameOrEmail() throws Exception {
        mvc.perform(formLogin().user("grace@example.com").password("correct horse battery")).andExpect(authenticated());
        mvc.perform(formLogin().user("ADA").password("correct horse battery")).andExpect(authenticated());
        mvc.perform(formLogin().user("ada@example.com").password("correct horse battery")).andExpect(authenticated());
    }

    @Test
    void fiveWrongPasswordsPauseSignIn() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(formLogin().user("anna@example.com").password("wrong")).andExpect(unauthenticated());
        }
        mvc.perform(formLogin().user("anna@example.com").password("correct horse battery"))
                .andExpect(unauthenticated());
    }

    // ---------- First sign-in ----------

    @Test
    void temporaryPasswordMustBeChangedBeforeSeeingTheDirectory() throws Exception {
        MvcResult login = mvc.perform(formLogin().user("alan").password(alanTemporaryPassword))
                .andExpect(authenticated()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession();

        mvc.perform(get("/members").session(session))
                .andExpect(redirectedUrl("/account/password"));

        mvc.perform(post("/account/password").session(session).with(csrf())
                        .param("currentPassword", alanTemporaryPassword)
                        .param("newPassword", "short").param("confirmPassword", "short"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("at least 10 characters")));

        mvc.perform(post("/account/password").session(session).with(csrf())
                        .param("currentPassword", alanTemporaryPassword)
                        .param("newPassword", "enigma machine 1940").param("confirmPassword", "enigma machine 1940"))
                .andExpect(redirectedUrl("/members"));

        mvc.perform(get("/members").session(session)).andExpect(status().isOk());
        mvc.perform(formLogin().user("alan").password("enigma machine 1940")).andExpect(authenticated());
    }

    // ---------- List and search ----------

    @Test
    void listIsSortedAlphabeticallyByLastName() throws Exception {
        String html = mvc.perform(get("/members").with(user("grace@example.com")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        // Álvarez (A) < de la Cruz (D) < Hopper < Lovelace < Turing; accents and lower case sort naturally.
        assertThat(html).containsSubsequence("Álvarez", "de la Cruz", "Hopper", "Lovelace", "Turing");
    }

    @Test
    void searchMatchesFirstOrLastNameIgnoringCaseAndAccents() {
        assertThat(memberService.search("jose")).extracting(Member::getLastName).containsExactly("Álvarez");
        assertThat(memberService.search("ÁLVA")).extracting(Member::getFirstName).containsExactly("José");
        assertThat(memberService.search("grace hop")).extracting(Member::getLastName).containsExactly("Hopper");
        assertThat(memberService.search("turing alan")).hasSize(1);
        assertThat(memberService.search("a")).hasSize(5);
        assertThat(memberService.search("zzz")).isEmpty();
    }

    // ---------- Admin ----------

    @Test
    void regularMembersCannotAddOrDelete() throws Exception {
        long ada = members.findByUsername("ada").orElseThrow().getId();
        mvc.perform(get("/admin/members/new").with(user("grace@example.com").roles("USER")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/members/" + ada + "/delete").with(user("grace@example.com").roles("USER")).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(members.existsByUsername("ada")).isTrue();
    }

    @Test
    void adminAddsPersonWithPhoto() throws Exception {
        MockMultipartFile photo = new MockMultipartFile("photo", "me.png", "image/png", png(800, 600));
        MvcResult result = mvc.perform(multipart("/admin/members").file(photo)
                        .with(user("ada").roles("ADMIN")).with(csrf())
                        .param("firstName", "Katherine").param("lastName", "Johnson")
                        .param("birthDate", "1991-08-26").param("phone", "206-555-0199")
                        .param("email", "Katherine@Example.com").param("role", "USER"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("temporaryPassword"))
                .andReturn();

        Member k = members.findByEmail("katherine@example.com").orElseThrow();
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/admin/members/" + k.getId() + "/credentials");
        assertThat(k.getUsername()).isEqualTo("katherine@example.com");
        assertThat(k.isMustChangePassword()).isTrue();
        assertThat(k.isHasPhoto()).isTrue();

        byte[] jpeg = mvc.perform(get("/members/" + k.getId() + "/photo").with(user("ada")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andReturn().getResponse().getContentAsByteArray();
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
        assertThat(img.getWidth()).isEqualTo(400);
        assertThat(img.getHeight()).isEqualTo(400);

        String temp = (String) result.getFlashMap().get("temporaryPassword");
        mvc.perform(formLogin().user("katherine@example.com").password(temp)).andExpect(authenticated());
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {
        mvc.perform(multipart("/admin/members").with(user("ada").roles("ADMIN")).with(csrf())
                        .param("firstName", "Other").param("lastName", "Grace").param("email", "grace@example.com"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("already in the directory")));
    }

    @Test
    void deletedMemberLosesAccessImmediately() throws Exception {
        MvcResult login = mvc.perform(formLogin().user("grace@example.com").password("correct horse battery"))
                .andExpect(authenticated()).andReturn();
        MockHttpSession graceSession = (MockHttpSession) login.getRequest().getSession();

        long grace = members.findByEmail("grace@example.com").orElseThrow().getId();
        mvc.perform(post("/admin/members/" + grace + "/delete").with(user("ada").roles("ADMIN")).with(csrf()))
                .andExpect(redirectedUrl("/members"));
        assertThat(members.findById(grace)).isEmpty();

        mvc.perform(get("/members").session(graceSession)).andExpect(redirectedUrl("/login?removed"));
        mvc.perform(formLogin().user("grace@example.com").password("correct horse battery")).andExpect(unauthenticated());
    }

    @Test
    void adminCannotDeleteThemselvesOrTheLastAdmin() {
        long ada = members.findByUsername("ada").orElseThrow().getId();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> memberService.delete(ada, "ada"))
                .isInstanceOf(MemberException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> memberService.delete(ada, "someone-else"))
                .hasMessageContaining("last administrator");
    }

    @Test
    void resetPasswordGivesNewTemporaryPassword() throws Exception {
        long jose = members.findByEmail("jose@example.com").orElseThrow().getId();
        MvcResult r = mvc.perform(post("/admin/members/" + jose + "/reset-password")
                        .with(user("ada").roles("ADMIN")).with(csrf()))
                .andExpect(flash().attributeExists("temporaryPassword")).andReturn();
        String temp = (String) r.getFlashMap().get("temporaryPassword");
        mvc.perform(formLogin().user("jose@example.com").password("correct horse battery")).andExpect(unauthenticated());
        mvc.perform(formLogin().user("jose@example.com").password(temp)).andExpect(authenticated());
    }

    // ---------- Import and photos from the website ----------

    @Test
    void adminImportsSpreadsheetFromTheWebsiteAndDownloadsPasswordsOnce() throws Exception {
        MockMultipartFile csv = new MockMultipartFile("file", "members.csv", "text/csv",
                ("firstName,lastName,email\nMary,Jackson,mary@example.com\nDorothy,Vaughan,dorothy@example.com\n"
                        + "Ada,Lovelace,ada@example.com\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        MockHttpSession session = new MockHttpSession();
        mvc.perform(multipart("/admin/import").file(csv).session(session).with(user("ada").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Download passwords")));
        assertThat(members.existsByEmail("mary@example.com")).isTrue();
        assertThat(members.existsByEmail("dorothy@example.com")).isTrue();

        String passwords = mvc.perform(get("/admin/import/passwords.csv").session(session).with(user("ada").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(passwords).contains("mary@example.com").contains("dorothy@example.com").doesNotContain("ada@");
        String maryPassword = passwords.lines().filter(l -> l.contains("mary@")).findFirst().orElseThrow().split(",")[4];
        mvc.perform(formLogin().user("mary@example.com").password(maryPassword)).andExpect(authenticated());

        mvc.perform(get("/admin/import/passwords.csv").session(session).with(user("ada").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/import?gone"));
    }

    @Test
    void importRejectsExcelFilesWithHelpfulMessage() throws Exception {
        MockMultipartFile xlsx = new MockMultipartFile("file", "members.xlsx", "application/octet-stream", new byte[]{1, 2});
        mvc.perform(multipart("/admin/import").file(xlsx).with(user("ada").roles("ADMIN")).with(csrf()))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Save it as CSV")));
    }

    @Test
    void adminUploadsPhotosNamedByEmail() throws Exception {
        MockMultipartFile grace = new MockMultipartFile("photos", "Grace@Example.com.PNG", "image/png", png(500, 500));
        MockMultipartFile unknown = new MockMultipartFile("photos", "nobody@example.com.jpg", "image/jpeg", png(50, 50));
        MockMultipartFile broken = new MockMultipartFile("photos", "jose@example.com.jpg", "image/jpeg", "nope".getBytes());
        mvc.perform(multipart("/admin/photos").file(grace).file(unknown).file(broken)
                        .with(user("ada").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("nobody@example.com")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("JPEG or PNG")));
        Member g = members.findByEmail("grace@example.com").orElseThrow();
        assertThat(g.isHasPhoto()).isTrue();
        assertThat(g.getPhotoVersion()).isEqualTo(1);
        assertThat(members.findByEmail("jose@example.com").orElseThrow().isHasPhoto()).isFalse();
    }

    @Test
    void adminChangesOnePersonsPhotoAndTheLinkChangesSoPhonesRefresh() throws Exception {
        long alan = members.findByUsername("alan").orElseThrow().getId();
        for (int i = 0; i < 2; i++) {
            mvc.perform(multipart("/admin/members/" + alan + "/photo")
                            .file(new MockMultipartFile("photo", "a.png", "image/png", png(300, 300)))
                            .with(user("ada").roles("ADMIN")).with(csrf()))
                    .andExpect(redirectedUrl("/members/" + alan))
                    .andExpect(flash().attribute("message", "Photo updated."));
        }
        assertThat(members.findById(alan).orElseThrow().getPhotoVersion()).isEqualTo(2);
        mvc.perform(get("/members/" + alan).with(user("ada")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/photo?v=2")));
    }

    @Test
    void regularMembersCannotImportOrUploadPhotos() throws Exception {
        mvc.perform(get("/admin/import").with(user("grace@example.com").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/photos").with(user("grace@example.com").roles("USER"))).andExpect(status().isForbidden());
    }

    // ---------- Fresh server ----------

    @Test
    void firstAdministratorIsCreatedOnAnEmptyServer() throws Exception {
        photos.deleteAll();
        members.deleteAll();
        assertThat(memberService.ensureAdmin("Owner@Example.com", "first-password-123", "Olga", "Owner")).isPresent();
        Member owner = members.findByEmail("owner@example.com").orElseThrow();
        assertThat(owner.isAdmin()).isTrue();
        assertThat(owner.isMustChangePassword()).isTrue();
        mvc.perform(formLogin().user("owner@example.com").password("first-password-123")).andExpect(authenticated());
        // Runs on every start, but does nothing once an admin exists.
        assertThat(memberService.ensureAdmin("other@example.com", "another-password", "A", "B")).isEmpty();
    }

    @Test
    void existingMemberCanBeMadeTheFirstAdministrator() {
        Member ada = members.findByUsername("ada").orElseThrow();
        ada.setRole(Role.USER);
        members.save(ada);
        assertThat(memberService.ensureAdmin("grace@example.com", "", "x", "y")).isPresent();
        assertThat(members.findByEmail("grace@example.com").orElseThrow().isAdmin()).isTrue();
    }

    @Test
    void reimportUpdatesDetailsButKeepsPasswordAndAdminRole() throws Exception {
        String before = members.findByUsername("ada").orElseThrow().getPasswordHash();
        MemberImporter.Result r = importer.importCsv(
                "firstName,lastName,birthDate,phone,email,role\n"
                        + "Augusta Ada,King,1815-12-10,+44 20 7946 0000,ADA@example.com,\n"
                        + "Grace,Hopper,,,grace@example.com,ADMIN\n", null);
        assertThat(r.imported()).isZero();
        assertThat(r.existing()).isEqualTo(2);
        Member ada = members.findByUsername("ada").orElseThrow();
        assertThat(ada.getFullName()).isEqualTo("Augusta Ada King");
        assertThat(ada.getPhone()).isEqualTo("+44 20 7946 0000");
        assertThat(ada.isAdmin()).isTrue();                       // blank role never demotes
        assertThat(ada.getPasswordHash()).isEqualTo(before);      // password untouched
        Member grace = members.findByEmail("grace@example.com").orElseThrow();
        assertThat(grace.isAdmin()).isTrue();                     // can be promoted
        assertThat(grace.getPhone()).isEqualTo("206-555-0100");   // blank phone keeps the old one
    }

    // ---------- Phones ----------

    @Test
    void staleFormSendsPersonBackToTryAgainInsteadOfAccessDenied() throws Exception {
        long jose = members.findByEmail("jose@example.com").orElseThrow().getId();
        mvc.perform(post("/admin/members/" + jose + "/delete").with(user("ada").roles("ADMIN"))
                        .header("Referer", "http://localhost/members/" + jose))
                .andExpect(redirectedUrl("/members/" + jose + "?expired"));
        mvc.perform(post("/login").param("username", "ada").param("password", "x"))
                .andExpect(redirectedUrl("/login?expired"));
        assertThat(members.existsById(jose)).isTrue();
    }

    @Test
    void emptyDirectoryOffersImportToAdmin() throws Exception {
        photos.deleteAll();
        members.deleteAll();
        memberService.ensureAdmin("owner@example.com", "first-password-123", "Olga", "Owner");
        Member owner = members.findByEmail("owner@example.com").orElseThrow();
        owner.setPassword(passwordEncoder.encode("first-password-123"), false);
        members.save(owner);
        mvc.perform(get("/members").with(user("owner@example.com").roles("ADMIN")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("The directory is empty so far")));
    }

    // ---------- Spreadsheet import ----------

    @Test
    void importsSpreadsheetWithPhotosAndIsSafeToRerun(@TempDir Path dir) throws Exception {
        Path csv = dir.resolve("members.csv");
        Files.writeString(csv, "﻿First Name,Last Name,Date of Birth,Phone Number,Email,Role\r\n"
                + "Mary,\"Jackson, Jr.\",4/9/1991,206-555-0110,mary@example.com,\r\n"
                + "Dorothy,Vaughan,1990-09-20,,DOROTHY@example.com,admin\r\n"
                + "Bad,Row,not-a-date,,bad@example.com,\r\n"
                + "Ada,Lovelace,,,ada@example.com,\r\n");
        Path photosDir = Files.createDirectories(dir.resolve("photos"));
        Files.write(photosDir.resolve("mary@example.com.PNG"), png(300, 500));
        Path out = dir.resolve("passwords.csv");

        MemberImporter.Result r = importer.importFile(csv, photosDir, out);

        assertThat(r.imported()).isEqualTo(2);
        assertThat(r.existing()).isEqualTo(1); // Ada already exists
        assertThat(r.problems()).anyMatch(p -> p.contains("line 4") && p.contains("not-a-date"));
        Member mary = members.findByEmail("mary@example.com").orElseThrow();
        assertThat(mary.getLastName()).isEqualTo("Jackson, Jr.");
        assertThat(mary.getBirthDate()).isEqualTo(LocalDate.of(1991, 4, 9));
        assertThat(mary.isHasPhoto()).isTrue();
        assertThat(members.findByEmail("dorothy@example.com").orElseThrow().getRole()).isEqualTo(Role.ADMIN);
        assertThat(Files.readAllLines(out)).hasSize(3).first().asString().startsWith("firstName");

        MemberImporter.Result again = importer.importFile(csv, photosDir, out);
        assertThat(again.imported()).isZero();
        assertThat(again.existing()).isEqualTo(3);
    }

    private static byte[] png(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
