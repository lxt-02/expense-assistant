package com.expenseassistant.admin;

import com.expenseassistant.admin.AdminQueries.FailedEvent;
import com.expenseassistant.ai.AiCallLog;
import com.expenseassistant.common.ApiException;
import com.expenseassistant.link.ZaloLinkService;
import com.expenseassistant.zalo.InboundEventQueue;
import com.expenseassistant.zalo.InboundEventQueue.RetryResult;
import com.expenseassistant.zalo.MessageQuota;
import com.expenseassistant.zalo.ZaloLinkRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Clock;
import java.time.YearMonth;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only for the role ADMIN, see SecurityConfig. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    public record Overview(YearMonth month, int sentMessages, int messageLimit, int weeklyReportLimit,
            int aiCallsToday, int aiDailyLimit, long waitingEvents, long failedEvents, long failedMessages,
            long linkedUsers, int linkedUserLimit) {
    }

    private final AdminQueries queries;
    private final MessageQuota messageQuota;
    private final AiCallLog aiCallLog;
    private final ZaloLinkRepository linkRepository;
    private final InboundEventQueue eventQueue;
    private final Clock clock;

    AdminController(AdminQueries queries, MessageQuota messageQuota, AiCallLog aiCallLog,
            ZaloLinkRepository linkRepository, InboundEventQueue eventQueue, Clock clock) {
        this.queries = queries;
        this.messageQuota = messageQuota;
        this.aiCallLog = aiCallLog;
        this.linkRepository = linkRepository;
        this.eventQueue = eventQueue;
        this.clock = clock;
    }

    @GetMapping("/overview")
    public Overview overview() {
        return new Overview(YearMonth.now(clock), messageQuota.sentThisMonth(), MessageQuota.MONTHLY_LIMIT,
                MessageQuota.REPORT_LIMIT, aiCallLog.callsToday(), AiCallLog.DAILY_LIMIT,
                queries.countWaitingEvents(), queries.countFailedEvents(), queries.countFailedMessages(),
                linkRepository.count(), ZaloLinkService.MAX_LINKS);
    }

    @GetMapping("/failed-events")
    PagedModel<FailedEvent> failedEvents(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return new PagedModel<>(queries.failedEvents(PageRequest.of(page, size)));
    }

    @PostMapping("/failed-events/{id}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retry(@PathVariable long id) {
        RetryResult result = eventQueue.retryFailed(id);
        if (result == RetryResult.NOT_FOUND) {
            throw ApiException.notFound();
        }
        if (result == RetryResult.NOT_FAILED) {
            throw ApiException.conflict("EVENT_NOT_FAILED", "Only a failed event can run again");
        }
    }
}
