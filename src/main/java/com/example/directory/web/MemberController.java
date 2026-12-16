package com.example.directory.web;

import com.example.directory.member.Member;
import com.example.directory.member.MemberService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.List;

@Controller
public class MemberController {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/members";
    }

    @GetMapping("/login")
    public String login(Authentication auth) {
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            return "redirect:/members";
        }
        return "login";
    }

    /** The A–Z list. {@code q} filters by first or last name. */
    @GetMapping("/members")
    public String list(@RequestParam(name = "q", required = false, defaultValue = "") String q, Model model) {
        List<Member> found = memberService.search(q);
        model.addAttribute("q", q.strip());
        model.addAttribute("count", found.size());
        model.addAttribute("groups", MemberService.groupByLetter(found));
        return "members";
    }

    @GetMapping("/members/{id}")
    public String profile(@PathVariable long id, Model model) {
        model.addAttribute("member", memberService.find(id).orElseThrow(MemberController::notFound));
        return "member";
    }

    @GetMapping("/members/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable long id) {
        byte[] jpeg = memberService.photo(id).orElseThrow(MemberController::notFound);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                // "private": the phone may cache it, shared proxies may not.
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(jpeg);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
