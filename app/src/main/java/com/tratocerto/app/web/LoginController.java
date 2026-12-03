package com.tratocerto.app.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Controlador da página de autenticação por formulário. */
@Controller
public class LoginController {

    /** Renderiza o formulário de login SSR. */
    @GetMapping("/login")
    public String login() {
        return "login";
    }
}
