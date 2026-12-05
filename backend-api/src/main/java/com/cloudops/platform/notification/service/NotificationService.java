package com.cloudops.platform.notification.service;

import com.cloudops.platform.auth.entity.User;
import com.cloudops.platform.auth.repository.UserRepository;
import com.cloudops.platform.common.exception.ResourceNotFoundException;
import com.cloudops.platform.notification.entity.Notification;
import com.cloudops.platform.notification.repository.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationService(NotificationRepository notificationRepository, UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void notifyUser(UUID userId, String severity, String title, String message, String linkPath) {
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return;
        }
        Notification n = new Notification();
        n.setUser(user);
        n.setSeverity(severity);
        n.setTitle(title);
        n.setMessage(message);
        n.setLinkPath(linkPath);
        notificationRepository.save(n);
    }

    @Transactional(readOnly = true)
    public NotificationListResponse listForUser(UUID userId) {
        List<NotificationDto> items = notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(n -> new NotificationDto(n.getId(), n.getSeverity(), n.getTitle(), n.getMessage(),
                        n.getLinkPath(), n.isRead(), n.getCreatedAt()))
                .toList();
        long unread = notificationRepository.countByUserIdAndReadFalse(userId);
        return new NotificationListResponse(unread, items);
    }

    @Transactional
    public NotificationDto markAsRead(UUID userId, UUID notificationId) {
        Notification n = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", notificationId));
        n.setRead(true);
        Notification saved = notificationRepository.save(n);
        return new NotificationDto(saved.getId(), saved.getSeverity(), saved.getTitle(), saved.getMessage(),
                saved.getLinkPath(), saved.isRead(), saved.getCreatedAt());
    }

    @Transactional
    public void markAllAsRead(UUID userId) {
        List<Notification> items = notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId);
        for (Notification n : items) {
            if (!n.isRead()) {
                n.setRead(true);
            }
        }
        notificationRepository.saveAll(items);
    }

    public record NotificationDto(UUID id, String severity, String title, String message,
                                  String linkPath, boolean read, Instant createdAt) {}

    public record NotificationListResponse(long unreadCount, List<NotificationDto> items) {}
}
