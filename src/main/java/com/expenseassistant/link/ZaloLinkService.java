package com.expenseassistant.link;

import com.expenseassistant.common.ApiException;
import com.expenseassistant.link.LinkCodes.NewCode;
import com.expenseassistant.user.UserRepository;
import com.expenseassistant.zalo.ZaloLink;
import com.expenseassistant.zalo.ZaloLinkRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Connects and disconnects a Zalo account (UC-02). */
@Service
@Transactional
public class ZaloLinkService {

    /** The number of people in the trial. */
    public static final int MAX_LINKS = 20;

    public enum Result {
        LINKED,
        WRONG_CODE,
        BLOCKED,
        TRIAL_FULL
    }

    private final LinkCodes linkCodes;
    private final ZaloLinkRepository linkRepository;
    private final UserRepository userRepository;
    private final JdbcClient jdbcClient;

    public ZaloLinkService(LinkCodes linkCodes, ZaloLinkRepository linkRepository, UserRepository userRepository,
            JdbcClient jdbcClient) {
        this.linkCodes = linkCodes;
        this.linkRepository = linkRepository;
        this.userRepository = userRepository;
        this.jdbcClient = jdbcClient;
    }

    NewCode createCode(Long userId, boolean aiConsent) {
        if (linkRepository.existsByUserId(userId)) {
            throw ApiException.conflict("ALREADY_LINKED", "Unlink the current Zalo account first");
        }
        if (linkRepository.count() >= MAX_LINKS) {
            throw ApiException.conflict("TRIAL_FULL", "The trial has no free places");
        }
        userRepository.findById(userId).orElseThrow().changeAiConsent(aiConsent);
        return linkCodes.create(userId);
    }

    public boolean looksLikeCode(String text) {
        return LinkCodes.hasCodeFormat(text);
    }

    /** True for a code that someone could still use. */
    @Transactional(readOnly = true)
    public boolean isOpenCode(String text) {
        return looksLikeCode(text) && linkCodes.isOpen(text);
    }

    /** Called for a Zalo account without a link. */
    public Result link(String zaloUserId, String code) {
        if (linkCodes.isBlocked(zaloUserId)) {
            return Result.BLOCKED;
        }
        // Two people linking at the same time must not share the last free place
        jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtextextended('zalo_links', 0))")
                .query((row, number) -> number)
                .single();
        if (linkCodes.isOpen(code) && linkRepository.count() >= MAX_LINKS) {
            return Result.TRIAL_FULL;
        }
        var userId = linkCodes.use(code);
        if (userId.isEmpty()) {
            linkCodes.recordFailure(zaloUserId);
            return Result.WRONG_CODE;
        }
        linkCodes.clearFailures(zaloUserId);
        linkRepository.saveAndFlush(new ZaloLink(zaloUserId, userId.get()));
        return Result.LINKED;
    }

    /** The ledger stays; the bot stops at once and waiting messages are not sent. */
    public void unlink(Long userId) {
        linkRepository.findByUserId(userId).ifPresent(link -> {
            linkRepository.delete(link);
            jdbcClient.sql("DELETE FROM pending_questions WHERE user_id = :userId").param("userId", userId).update();
            jdbcClient.sql("""
                            UPDATE outbound_messages SET status = 'SKIPPED'
                            WHERE status = 'PENDING' AND (chat_id = :zaloUserId OR chat_id IN
                                (SELECT chat_id FROM inbound_events WHERE zalo_user_id = :zaloUserId))
                            """)
                    .param("zaloUserId", link.getZaloUserId())
                    .update();
        });
    }
}
