package com.smartgrocery.backend.service;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class NotificationService {

    private final Map<String, Deque<String>> notificationsByUser = new ConcurrentHashMap<>();

    public void addNotification(String userEmail, String message) {
        notificationsByUser.computeIfAbsent(userEmail, k -> new ArrayDeque<>())
                .addFirst(Instant.now() + ": " + message);
        // Trim to last 50 notifications per user
        Deque<String> deque = notificationsByUser.get(userEmail);
        while (deque.size() > 50) {
            deque.removeLast();
        }
    }

    public List<String> getNotifications(String userEmail) {
        Deque<String> deque = notificationsByUser.get(userEmail);
        if (deque == null) return List.of();
        return new ArrayList<>(deque);
    }
}


