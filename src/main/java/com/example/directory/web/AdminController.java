package com.example.directory.web;

import com.example.directory.member.Member;
import com.example.directory.member.MemberException;
import com.example.directory.member.MemberService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;

/** Admin-only pages (protected by SecurityConfig: /admin/** requires ADMIN). */
@Controller
@RequestMapping("/admin/members")
public class AdminController {

    private final MemberService memberService;

    public AdminController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        model.addAttribute("form", new NewMemberForm());
        return "admin/new-member";
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("form") NewMemberForm form, BindingResult errors,
                         @RequestParam(name = "photo", required = false) MultipartFile photo,
                         Model model, RedirectAttributes redirect) throws IOException {
        if (errors.hasErrors()) {
            return "admin/new-member";
        }
        try {
            byte[] bytes = photo == null || photo.isEmpty() ? null : photo.getBytes();
            MemberService.Created created = memberService.create(form.toNewMember(), bytes);
            redirect.addFlashAttribute("temporaryPassword", created.temporaryPassword());
            redirect.addFlashAttribute("justCreated", true);
            return "redirect:/admin/members/" + created.member().getId() + "/credentials";
        } catch (MemberException e) {
            model.addAttribute("error", e.getMessage());
            return "admin/new-member";
        }
    }

    /** Shows a temporary password once, right after it was created. Reloading the page won't show it again. */
    @GetMapping("/{id}/credentials")
    public String credentials(@PathVariable long id, Model model) {
        if (!model.containsAttribute("temporaryPassword")) {
            return "redirect:/members/" + id;
        }
        Member member = memberService.find(id).orElseThrow(MemberController::notFound);
        model.addAttribute("member", member);
        return "admin/credentials";
    }

    @PostMapping("/{id}/reset-password")
    public String resetPassword(@PathVariable long id, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("temporaryPassword", memberService.resetPassword(id));
            return "redirect:/admin/members/" + id + "/credentials";
        } catch (MemberException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/members";
        }
    }

    @PostMapping("/{id}/photo")
    public String changePhoto(@PathVariable long id, @RequestParam(name = "photo", required = false) MultipartFile photo,
                              RedirectAttributes redirect) throws IOException {
        try {
            memberService.setPhoto(id, photo == null ? null : photo.getBytes());
            redirect.addFlashAttribute("message", "Photo updated.");
        } catch (MemberException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/members/" + id;
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable long id, Authentication auth, RedirectAttributes redirect) {
        try {
            String name = memberService.find(id).map(Member::getFullName).orElse("Member");
            memberService.delete(id, auth.getName());
            redirect.addFlashAttribute("message", name + " was removed from the directory.");
            return "redirect:/members";
        } catch (MemberException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/members/" + id;
        }
    }
}
