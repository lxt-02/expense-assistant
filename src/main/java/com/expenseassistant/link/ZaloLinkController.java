package com.expenseassistant.link;

import com.expenseassistant.common.AppProperties;
import com.expenseassistant.link.LinkCodes.NewCode;
import com.expenseassistant.user.CurrentUser;
import com.expenseassistant.zalo.ZaloLink;
import com.expenseassistant.zalo.ZaloLinkRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/zalo-link")
public class ZaloLinkController {

    public record LinkResponse(boolean linked, Instant linkedAt, String botName, String botUrl) {
    }

    public record CodeRequest(@NotNull Boolean aiConsent) {
    }

    public record CodeResponse(String code, Instant expiresAt) {
    }

    private final ZaloLinkService linkService;
    private final ZaloLinkRepository linkRepository;
    private final CurrentUser currentUser;
    private final AppProperties.Zalo properties;

    public ZaloLinkController(ZaloLinkService linkService, ZaloLinkRepository linkRepository,
            CurrentUser currentUser, AppProperties properties) {
        this.linkService = linkService;
        this.linkRepository = linkRepository;
        this.currentUser = currentUser;
        this.properties = properties.zalo();
    }

    @GetMapping
    public LinkResponse get() {
        Instant linkedAt = linkRepository.findByUserId(currentUser.id()).map(ZaloLink::getLinkedAt).orElse(null);
        String botUrl = StringUtils.hasText(properties.botUrl()) ? properties.botUrl() : null;
        return new LinkResponse(linkedAt != null, linkedAt, properties.botName(), botUrl);
    }

    @PostMapping("/code")
    public CodeResponse createCode(@Valid @RequestBody CodeRequest request) {
        NewCode code = linkService.createCode(currentUser.id(), request.aiConsent());
        return new CodeResponse(code.code(), code.expiresAt());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink() {
        linkService.unlink(currentUser.id());
    }
}
