package dev.kadr;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;

import java.util.function.LongConsumer;

/** Reports the network that the device currently uses, starting with the present one. */
final class NetworkMonitor extends ConnectivityManager.NetworkCallback {
    private final ConnectivityManager manager;
    private final LongConsumer listener;

    NetworkMonitor(Context context, Handler handler, LongConsumer listener) {
        this.listener = listener;
        manager = SystemServices.lasting(context, ConnectivityManager.class);
        manager.registerDefaultNetworkCallback(this, handler);
    }

    @Override
    public void onAvailable(Network network) {
        listener.accept(network.getNetworkHandle());
    }

    void stop() {
        manager.unregisterNetworkCallback(this);
    }
}
