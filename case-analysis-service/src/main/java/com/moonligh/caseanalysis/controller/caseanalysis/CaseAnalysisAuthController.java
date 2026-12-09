package com.moonligh.caseanalysis.controller.caseanalysis;

import com.moonligh.caseanalysis.infra.demoauth.DemoTokenService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 案情分析演示环境的认证入口。账号和密码只从本地配置读取。 */
@RestController
@RequestMapping("/legal-ai/auth")
@RequiredArgsConstructor
public class CaseAnalysisAuthController {

    private final DemoTokenService demoTokens;
    private final Environment environment;

    @PostMapping("/login")
    public Map<String, String> login(
            @RequestBody Map<String, String> body,
            jakarta.servlet.http.HttpServletResponse response) {
        String account = body.getOrDefault("account", "");
        String password = body.getOrDefault("password", "");
        String expectedAccount = environment.getProperty("legal-ai.demo-auth.account", "");
        String expectedPassword = environment.getProperty("legal-ai.demo-auth.password", "");
        if (expectedAccount.isBlank() || expectedPassword.isBlank()
                || !expectedAccount.equals(account) || !expectedPassword.equals(password)) {
            throw new IllegalArgumentException("账号或密码错误");
        }
        String token = demoTokens.issue("demo-tenant", "demo-user");
        response.addHeader(HttpHeaders.SET_COOKIE,
                ResponseCookie.from("law_demo_token", token).httpOnly(true).path("/").sameSite("Lax").build().toString());
        return Map.of("token", token, "tenantId", "demo-tenant", "userId", "demo-user");
    }
}
