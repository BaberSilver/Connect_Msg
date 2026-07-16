package com.example.connect_message;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class ReliableLocalBroadcaster implements LocalBroadcasterAPI{

    private static final String TAG = "Nearby";
    private static final String SERVICE_ID = "com.example.connect_message.SERVICE_ID";

    private static final Strategy STRATEGY = Strategy.P2P_CLUSTER;

    private final ConnectionsClient connectionsClient;
    private final MessageListener listener;
    private final Set<String> connectedEndpoints = Collections.synchronizedSet(new HashSet<>());
    private final Set<String> pendingEndpoints = Collections.synchronizedSet(new HashSet<>());
    private final String localUserName = android.os.Build.MODEL;

    public ReliableLocalBroadcaster(Context context, MessageListener listener) {
        this.connectionsClient = Nearby.getConnectionsClient(context);
        this.listener = listener;
    }

    @Override
    public void initialize() {
        shutdown();
        startAdvertising();
        startDiscovery();
    }

    private void startAdvertising() {
        AdvertisingOptions options = new AdvertisingOptions.Builder().setStrategy(STRATEGY).build();
        connectionsClient.startAdvertising(localUserName, SERVICE_ID, lifecycleCallback, options)
                .addOnSuccessListener(unused -> listener.onStatusChanged("Broadcasting..."))
                .addOnFailureListener(e -> listener.onStatusChanged("Broadcast failed: " + e.getMessage()));
    }
    private final ConnectionLifecycleCallback lifecycleCallback = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@NonNull String id, @NonNull ConnectionInfo connectionInfo) {
            listener.onStatusChanged("Connecting to " + connectionInfo.getEndpointName() + " (Auth: " + connectionInfo.getAuthenticationDigits() + ")");
            connectionsClient.acceptConnection(id, payloadCallback);
        }
        @Override
        public void onConnectionResult(@NonNull String id, @NonNull ConnectionResolution connectionResolution) {
            pendingEndpoints.remove(id);
            if(connectionResolution.getStatus().isSuccess()){
                connectedEndpoints.add(id);
                listener.onStatusChanged("Connected to: "+connectedEndpoints.size());
            } else {
                listener.onStatusChanged("Connection failed: " + connectionResolution.getStatus().getStatusMessage());
            }
        }

        @Override
        public void onDisconnected(@NonNull String id) {
            connectedEndpoints.remove(id);
            pendingEndpoints.remove(id);
            listener.onStatusChanged("Peers remaining: "+connectedEndpoints.size());
        }
    };

    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String s, @NonNull Payload payload) {
            if(payload.getType() == Payload.Type.BYTES){
                listener.onReceive(payload.asBytes());
            }
        }
        @Override
        public void onPayloadTransferUpdate(@NonNull String s, @NonNull PayloadTransferUpdate payloadTransferUpdate) {
            if (payloadTransferUpdate.getStatus() == PayloadTransferUpdate.Status.SUCCESS) {
                Log.d("Nearby", "Payload transfer complete");
            }
        }
    };

    private void startDiscovery() {
        DiscoveryOptions options = new DiscoveryOptions.Builder().setStrategy(STRATEGY).build();
        connectionsClient.startDiscovery(SERVICE_ID,discoveryCallback,options)
                .addOnSuccessListener(unused -> Log.d("Nearby", "Discovery started"))
                .addOnFailureListener(e -> Log.e("Nearby", "Discovery failed", e));
    }

    private final EndpointDiscoveryCallback discoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String id, @NonNull DiscoveredEndpointInfo discoveredEndpointInfo) {
            if (connectedEndpoints.contains(id) || pendingEndpoints.contains(id)) {
                return;
            }
            pendingEndpoints.add(id);
            connectionsClient.requestConnection(localUserName, id, lifecycleCallback)
                    .addOnFailureListener(e -> {
                        pendingEndpoints.remove(id);
                        Log.e(TAG, "requestConnection failed for " + id, e);
                    });
        }
        @Override
        public void onEndpointLost(@NonNull String id) {
            pendingEndpoints.remove(id);
        }
    };

    @Override
    public void broadcast(byte[] data) {
        if(!connectedEndpoints.isEmpty()){
            connectionsClient.sendPayload(new ArrayList<>(connectedEndpoints),Payload.fromBytes(data));
        }
    }

    @Override
    public void shutdown() {
        connectionsClient.stopAllEndpoints();
        connectionsClient.stopAdvertising();
        connectionsClient.stopDiscovery();
        connectedEndpoints.clear();
        pendingEndpoints.clear();
    }
}
