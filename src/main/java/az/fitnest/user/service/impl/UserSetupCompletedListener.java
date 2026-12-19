package az.fitnest.user.service.impl;

import az.fitnest.user.dto.event.UserSetupCompletedEvent;
import az.fitnest.user.repository.UserProfileRepository;
import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.service.EventIdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UserSetupCompletedListener {
    private final UserProfileRepository userProfileRepository;
    private final EventIdempotencyService idempotencyService;
    private final az.fitnest.user.service.AdminUserService adminUserService;

    @KafkaListener(topics = "user-setup-completed", groupId = "user-backend", containerFactory = "userSetupCompletedKafkaListenerContainerFactory")
    public void onSetupCompleted(UserSetupCompletedEvent event) {
        if (event == null || event.getUserId() == null) return;
        if (!idempotencyService.markProcessedIfNew(event.getEventId())) return;
        Long userId = event.getUserId();
        UserProfile profile = userProfileRepository.findById(userId).orElseGet(() -> {
            UserProfile p = new UserProfile();
            p.setUserId(userId);
            return p;
        });
        userProfileRepository.save(profile);
        // A new customer: the admin list and cards count them from now.
        adminUserService.invalidateListCaches();
    }
}
