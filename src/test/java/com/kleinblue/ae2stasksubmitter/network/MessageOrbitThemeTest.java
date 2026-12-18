/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.network;

import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MessageOrbitThemeTest {

    @Test
    void everyThemeRoundTripsInTwoBytesAndOnlyForTheOpenWindow() {
        ByteBuf buf = Unpooled.buffer();
        try {
            for (OrbitTheme theme : OrbitTheme.values()) {
                new MessageOrbitTheme(41, theme).toBytes(buf.clear());
                assertThat(buf.readableBytes()).isEqualTo(2);
                MessageOrbitTheme decoded = new MessageOrbitTheme();
                decoded.fromBytes(buf);
                assertThat(decoded.requestedTheme(41)).isSameAs(theme);
                assertThat(decoded.requestedTheme(42)).isNull();
            }
        } finally {
            buf.release();
        }
    }

    @Test
    void invalidRequestsAreDroppedBeforeSchedulingServerWork() {
        MessageOrbitTheme.Handler handler = new MessageOrbitTheme.Handler();
        byte[][] malformed = { {}, { 1 }, { 0, 1 }, { 1, 8 }, { 1, -1 }, { 1, 1, 0 } };
        for (byte[] bytes : malformed) {
            ByteBuf buf = Unpooled.wrappedBuffer(bytes);
            try {
                MessageOrbitTheme packet = new MessageOrbitTheme(1, OrbitTheme.JADE);
                packet.fromBytes(buf);
                assertThat(packet.requestedTheme(1)).isNull();
                assertThat(handler.onMessage(packet, null)).isNull();
            } finally {
                buf.release();
            }
        }
    }

}
