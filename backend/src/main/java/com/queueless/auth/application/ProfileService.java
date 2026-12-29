package com.queueless.auth.application;

import java.util.List;
import java.util.UUID;

import com.queueless.auth.domain.AppUser;
import com.queueless.auth.persistence.AppUserRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {

    private final AppUserRepository users;
    private final RoleContexts roleContexts;

    ProfileService(AppUserRepository users, RoleContexts roleContexts) {
        this.users = users;
        this.roleContexts = roleContexts;
    }

    public AppUser user(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    public List<RoleContext> contexts(UUID userId) {
        return roleContexts.of(userId);
    }

    @Transactional
    public void update(UUID userId, String fullName, String phone, int version) {
        AppUser user = user(userId);
        if (user.getVersion() != version) {
            throw new BusinessException(ErrorCode.STALE_VERSION);
        }
        user.updateProfile(fullName, phone);
    }
}
