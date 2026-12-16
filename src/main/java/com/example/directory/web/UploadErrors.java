package com.example.directory.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.support.RequestContextUtils;

/** Turns "upload too big" into a friendly message on the page the admin came from. */
@ControllerAdvice
public class UploadErrors {

    @ExceptionHandler({MaxUploadSizeExceededException.class, MultipartException.class})
    public String tooLarge(HttpServletRequest request) {
        RequestContextUtils.getOutputFlashMap(request).put("error",
                "The upload was too large. Each photo can be up to 15 MB and one upload up to 100 MB — "
                        + "try fewer photos at a time.");
        return "redirect:" + Referer.samePagePath(request, "/members");
    }
}
