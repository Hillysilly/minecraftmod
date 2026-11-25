package com.hillysilly.hillysillymod.fakeplayer;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import org.jspecify.annotations.Nullable;

/**
 * The network connection of a fake player: a server-side connection with no
 * client at the other end.
 *
 * <p>It has a real (embedded, unconnected) netty channel, because Forge keeps
 * its per-connection networking state on channel attributes and would fail on
 * a null channel the first time anything sends this player a mod packet. No
 * packet is ever written to that channel: {@link #send} hands each packet to
 * the {@link FakePlayer} instead, which answers the few a client has to answer
 * (teleport confirmations, its own knockback), and then reports the send as
 * done so that follow-up actions vanilla chains on a packet - closing the
 * connection after a kick message, for one - still happen.
 */
public class FakeConnection extends Connection {
    private @Nullable FakePlayer player;
    private boolean disconnecting;

    public FakeConnection() {
        super(PacketFlow.SERVERBOUND);
        // Opened by the mod's access transformer; vanilla sets it in channelActive.
        this.channel = new EmbeddedChannel();
    }

    void attach(FakePlayer player) {
        this.player = player;
    }

    @Override
    public void send(Packet<?> packet, final @Nullable ChannelFutureListener listener, boolean flush) {
        if (this.player != null) {
            this.player.receive(packet);
        }
        if (listener != null) {
            try {
                listener.operationComplete(this.channel().newSucceededFuture());
            } catch (Exception e) {
                FakePlayers.LOGGER.warn("Fake player packet listener failed", e);
            }
        }
    }

    @Override
    public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> protocol, T packetListener) {
        // Vanilla also queues a pipeline change on the channel; there is no
        // pipeline here, so drop that message once the listener is in place.
        super.setupInboundProtocol(protocol, packetListener);
        ((EmbeddedChannel) this.channel()).releaseOutbound();
    }

    @Override
    public void setupOutboundProtocol(ProtocolInfo<?> protocol) {
    }

    @Override
    public void flushChannel() {
    }

    @Override
    public void setReadOnly() {
    }

    /**
     * Vanilla calls this straight after closing a connection, but for a real
     * one the close only lands a moment later, so the player always leaves
     * the player list on a later tick. Here the close is instant; leaving at
     * once would pull the player out from under code that is walking that
     * list (shutdown kicks everyone in an index loop and skipped every other
     * fake player). So it waits a tick, too.
     */
    @Override
    public void handleDisconnection() {
        if (this.player == null || this.disconnecting) {
            super.handleDisconnection();
            return;
        }
        this.disconnecting = true;
        MinecraftServer server = this.player.level().getServer();
        server.schedule(new TickTask(server.getTickCount(), super::handleDisconnection));
    }
}
