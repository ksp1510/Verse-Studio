package com.versestudio.auth.application;

import com.versestudio.auth.domain.EmailAddresses;
import com.versestudio.auth.domain.UserAccount;
import com.versestudio.auth.infrastructure.UserAccountRepository;
import com.versestudio.common.audit.AuditLogService;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Creates the single owner account on first start. Public registration does not exist
 * (TDD §14). An existing account is never modified here.
 */
@Component
public class OwnerAccountInitializer implements ApplicationRunner {

    static final int MIN_PASSWORD_LENGTH = 12;
    private static final Logger log = LoggerFactory.getLogger(OwnerAccountInitializer.class);

    private final UserAccountRepository users;
    private final PasswordEncoder passwordEncoder;
    private final OwnerProperties owner;
    private final AuditLogService audit;

    public OwnerAccountInitializer(UserAccountRepository users, PasswordEncoder passwordEncoder,
                                   OwnerProperties owner, AuditLogService audit) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.owner = owner;
        this.audit = audit;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            if (StringUtils.hasText(owner.password())) {
                log.warn("An owner account already exists; VERSE_OWNER_PASSWORD is ignored. Remove it from the environment.");
            }
            return;
        }
        if (!StringUtils.hasText(owner.email()) || !StringUtils.hasText(owner.password())) {
            log.warn("No owner account yet. Set VERSE_OWNER_EMAIL and VERSE_OWNER_PASSWORD and restart to create it.");
            return;
        }
        if (owner.password().length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "VERSE_OWNER_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        UserAccount account = users.save(new UserAccount(
                EmailAddresses.normalize(owner.email()), owner.displayName(), passwordEncoder.encode(owner.password())));
        audit.record(account.getId(), "auth.owner.created", "user", account.getId(), Map.of());
        log.info("Created owner account {}. Remove VERSE_OWNER_PASSWORD from the environment.", account.getId());
    }
}
