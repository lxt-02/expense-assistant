package com.expenseassistant.account;

import com.expenseassistant.security.SignInSessions;
import com.expenseassistant.user.CurrentUser;
import com.expenseassistant.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The account of the signed-in user. */
@RestController
@RequestMapping("/api/me")
public class AccountController {

    /** A missing field stays as it is. */
    public record SettingsRequest(Boolean aiConsent, Boolean weeklyReport) {
    }

    public record DeleteRequest(@NotBlank @Size(max = 200) String password) {
    }

    private final AccountSettings accountSettings;
    private final AccountDeletion accountDeletion;
    private final AccountResponses accountResponses;
    private final UserRepository userRepository;
    private final SignInSessions sessions;
    private final CurrentUser currentUser;

    public AccountController(AccountSettings accountSettings, AccountDeletion accountDeletion,
            AccountResponses accountResponses, UserRepository userRepository, SignInSessions sessions,
            CurrentUser currentUser) {
        this.accountSettings = accountSettings;
        this.accountDeletion = accountDeletion;
        this.accountResponses = accountResponses;
        this.userRepository = userRepository;
        this.sessions = sessions;
        this.currentUser = currentUser;
    }

    @GetMapping
    public AccountResponse get() {
        return accountResponses.of(userRepository.findById(currentUser.id()).orElseThrow());
    }

    @PatchMapping("/settings")
    public AccountResponse changeSettings(@RequestBody SettingsRequest request) {
        return accountResponses.of(
                accountSettings.change(currentUser.id(), request.aiConsent(), request.weeklyReport()));
    }

    @PostMapping("/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@Valid @RequestBody DeleteRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        accountDeletion.delete(currentUser.id(), body.password());
        sessions.end(request, response);
    }
}
