package com.expenseassistant.zalo;

/** Sends one message to Zalo. */
public interface ZaloSender {

    /**
     * @throws MessageRefusedException when trying again is useless, for example because the user blocked the bot
     * @throws RuntimeException        for any other error
     */
    void send(String chatId, String text);
}
