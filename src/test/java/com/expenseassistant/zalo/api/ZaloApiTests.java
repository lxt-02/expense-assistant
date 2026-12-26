package com.expenseassistant.zalo.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.expenseassistant.common.AppProperties;
import com.expenseassistant.common.AppProperties.ZaloMode;
import com.expenseassistant.zalo.InboundEventQueue;
import com.expenseassistant.zalo.IncomingMessage;
import com.expenseassistant.zalo.MessageRefusedException;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class ZaloApiTests {

    static final String UPDATE = """
            {"event_name": "message.text.received", "message": {
                "from": {"id": "u1", "display_name": "Lan", "is_bot": false},
                "chat": {"id": "c1", "chat_type": "PRIVATE"},
                "text": "ăn trưa 45k", "message_id": "m1", "date": 1766634000000}}""";
    private static final IncomingMessage MESSAGE =
            new IncomingMessage("m1", "u1", "c1", "ăn trưa 45k", Instant.ofEpochMilli(1766634000000L));

    private final FakeZalo zalo = new FakeZalo();
    private final JsonMapper jsonMapper = new JsonMapper();
    private final ZaloApi api = api(zalo.url());
    private final InboundEventQueue eventQueue = mock(InboundEventQueue.class);
    private final ZaloUpdates updates = new ZaloUpdates(eventQueue, Clock.systemUTC());

    @AfterEach
    void stop() {
        zalo.close();
    }

    @Test
    void sendsText() {
        api.send("c1", "Đã ghi");
        assertThat(zalo.calls).singleElement().asString()
                .startsWith("/botSECRET:1/sendMessage ")
                .contains("\"chat_id\":\"c1\"", "\"text\":\"Đã ghi\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"403 {\"ok\": false, \"error_code\": 403}", "200 {\"ok\": false, \"error_code\": 400}"})
    void refusedMessagesAreNotRetried(String answer) {
        zalo.answers.add(answer);
        assertThatThrownBy(() -> api.send("c1", "x")).isInstanceOf(MessageRefusedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"429 {\"ok\": false, \"error_code\": 429}", "502 <html>", "200 {\"ok\": false}"})
    void otherErrorsAreRetried(String answer) {
        zalo.answers.add(answer);
        assertThatThrownBy(() -> api.send("c1", "x")).isInstanceOf(ZaloApiException.class);
    }

    @Test
    void errorsNeverContainTheToken() {
        zalo.close();
        assertThatThrownBy(() -> api.send("c1", "x"))
                .hasNoCause().message().doesNotContain("SECRET");
    }

    @Test
    void pollingStoresMessages() throws Exception {
        zalo.answers.add("200 {\"ok\": true, \"result\": true}");
        zalo.answers.add("200 {\"ok\": true, \"result\": " + UPDATE + "}");
        new ZaloPoller(api, updates).poll();
        assertThat(zalo.calls).extracting(call -> call.split(" ")[0])
                .containsExactly("/botSECRET:1/deleteWebhook", "/botSECRET:1/getUpdates");
        verify(eventQueue).add(MESSAGE);
    }

    @Test
    void noNewMessageIsNotAnError() {
        zalo.answers.add("200 {\"ok\": false, \"error_code\": 408, \"description\": \"Request timeout\"}");
        updates.store(api.getUpdates());
        verify(eventQueue, never()).add(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"%s", "[%s]", "{\"ok\": true, \"result\": %s}", "{\"ok\": true, \"result\": [%s]}"})
    void readsEveryKnownShapeOfAnUpdate(String shape) {
        updates.store(jsonMapper.readTree(shape.formatted(UPDATE)));
        verify(eventQueue).add(MESSAGE);
    }

    @Test
    void ignoresGroupsBotsAndPictures() {
        for (String update : new String[] {
                UPDATE.replace("PRIVATE", "GROUP"),
                UPDATE.replace("\"is_bot\": false", "\"is_bot\": true"),
                UPDATE.replace("message.text.received", "message.image.received"),
                UPDATE.replace("\"text\"", "\"photo\""),
                "{}", "[]", "\"x\""}) {
            updates.store(jsonMapper.readTree(update));
        }
        verify(eventQueue, never()).add(any());
    }

    private ZaloApi api(String url) {
        return new ZaloApi(new AppProperties("", "", "",
                new AppProperties.Zalo(ZaloMode.POLLING, "", "", url, "SECRET:1", "", ""), null), jsonMapper);
    }
}
