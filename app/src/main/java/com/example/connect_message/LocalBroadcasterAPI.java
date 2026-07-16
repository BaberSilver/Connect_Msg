package com.example.connect_message;

public interface LocalBroadcasterAPI {
    interface MessageListener{
        void onReceive(byte[] data);
        void onStatusChanged(String status);
    }
    void initialize();
    void broadcast(byte[] data);
    void shutdown();
}
