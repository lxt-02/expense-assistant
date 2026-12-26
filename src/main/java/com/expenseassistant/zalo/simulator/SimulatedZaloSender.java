package com.expenseassistant.zalo.simulator;

import com.expenseassistant.zalo.ZaloSender;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Accepts every message without sending it. Read the replies through {@link SimulatorController}. */
@Component
@ConditionalOnProperty(name = "app.zalo.mode", havingValue = "simulator")
public class SimulatedZaloSender implements ZaloSender {

    @Override
    public void send(String chatId, String text) {
        // Nothing to do: the reply is already stored in outbound_messages
    }
}
