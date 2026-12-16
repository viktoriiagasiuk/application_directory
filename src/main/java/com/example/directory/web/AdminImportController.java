package com.example.directory.web;

import com.example.directory.importer.MemberImporter;
import com.example.directory.member.Member;
import com.example.directory.member.MemberException;
import com.example.directory.member.MemberService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Admin-only: import the member spreadsheet and upload photos in bulk, from the website. */
@Controller
@RequestMapping("/admin")
public class AdminImportController {

    static final String CREDENTIALS = "importCredentials";

    private final MemberImporter importer;
    private final MemberService memberService;

    public AdminImportController(MemberImporter importer, MemberService memberService) {
        this.importer = importer;
        this.memberService = memberService;
    }

    // ---------- Spreadsheet ----------

    @GetMapping("/import")
    public String importForm(HttpSession session, Model model) {
        model.addAttribute("pendingPasswords", session.getAttribute(CREDENTIALS) != null);
        return "admin/import";
    }

    @PostMapping("/import")
    public String importCsv(@RequestParam("file") MultipartFile file, HttpSession session, Model model) throws IOException {
        if (file.isEmpty()) {
            model.addAttribute("error", "Choose the CSV file exported from your spreadsheet.");
            return "admin/import";
        }
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("").toLowerCase(Locale.ROOT);
        if (name.endsWith(".xlsx") || name.endsWith(".xls") || name.endsWith(".numbers")) {
            model.addAttribute("error", "That is a spreadsheet file. Save it as CSV first "
                    + "(Excel: File → Save As → CSV UTF-8; Google Sheets: File → Download → CSV).");
            return "admin/import";
        }
        try {
            MemberImporter.Result result = importer.importCsv(new String(file.getBytes(), StandardCharsets.UTF_8), null);
            if (!result.credentials().isEmpty()) {
                @SuppressWarnings("unchecked")
                List<MemberImporter.Credential> pending = (List<MemberImporter.Credential>) session.getAttribute(CREDENTIALS);
                List<MemberImporter.Credential> all = new ArrayList<>(pending == null ? List.of() : pending);
                all.addAll(result.credentials());
                session.setAttribute(CREDENTIALS, all);
            }
            model.addAttribute("result", result);
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("pendingPasswords", session.getAttribute(CREDENTIALS) != null);
        return "admin/import";
    }

    /** Downloads the temporary passwords from the last import(s) once, then forgets them. */
    @GetMapping("/import/passwords.csv")
    public ResponseEntity<byte[]> downloadPasswords(HttpSession session) {
        @SuppressWarnings("unchecked")
        List<MemberImporter.Credential> pending = (List<MemberImporter.Credential>) session.getAttribute(CREDENTIALS);
        if (pending == null) {
            return ResponseEntity.status(303).header(HttpHeaders.LOCATION, "/admin/import?gone").build();
        }
        session.removeAttribute(CREDENTIALS);
        // Excel needs the BOM to read accented names (José) correctly.
        String csv = "﻿" + String.join("\r\n", MemberImporter.credentialsCsv(pending, true)) + "\r\n";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("temporary-passwords.csv").build().toString())
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    // ---------- Photos ----------

    public record PhotoResult(List<String> added, List<String> problems) {
    }

    @GetMapping("/photos")
    public String photosForm() {
        return "admin/photos";
    }

    /** Each file must be named after the person's email, e.g. ada@example.com.jpg. Existing photos are replaced. */
    @PostMapping("/photos")
    public String uploadPhotos(@RequestParam(name = "photos", required = false) List<MultipartFile> files, Model model)
            throws IOException {
        List<String> added = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (MultipartFile file : files == null ? List.<MultipartFile>of() : files) {
            if (file.isEmpty()) {
                continue;
            }
            String fileName = Optional.ofNullable(file.getOriginalFilename()).orElse("");
            fileName = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1);
            int dot = fileName.lastIndexOf('.');
            String email = (dot > 0 ? fileName.substring(0, dot) : fileName).strip().toLowerCase(Locale.ROOT);
            Optional<Member> member = memberService.findByEmail(email);
            if (member.isEmpty()) {
                problems.add(fileName + ": nobody in the directory has the email " + email);
                continue;
            }
            try {
                memberService.setPhoto(member.get().getId(), file.getBytes());
                added.add(member.get().getFullName());
            } catch (MemberException e) {
                problems.add(fileName + ": " + e.getMessage());
            }
        }
        if (added.isEmpty() && problems.isEmpty()) {
            model.addAttribute("error", "Choose one or more photos to upload.");
        }
        model.addAttribute("result", new PhotoResult(added, problems));
        return "admin/photos";
    }
}
