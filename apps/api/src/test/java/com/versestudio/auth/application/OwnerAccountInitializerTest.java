package com.versestudio.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.versestudio.auth.domain.UserAccount;
import com.versestudio.auth.infrastructure.UserAccountRepository;
import com.versestudio.common.audit.AuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

class OwnerAccountInitializerTest {

    private final PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private UserAccountRepository users;
    private AuditLogService audit;

    @BeforeEach
    void setUp() {
        users = mock(UserAccountRepository.class);
        audit = mock(AuditLogService.class);
        when(users.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void run(OwnerProperties owner) {
        new OwnerAccountInitializer(users, encoder, owner, audit).run(new DefaultApplicationArguments());
    }

    @Test
    void createsOwnerWithNormalizedEmailAndHashedPassword() {
        when(users.count()).thenReturn(0L);

        run(new OwnerProperties("  Poet@Example.COM ", "a-long-enough-password", "Poet"));

        ArgumentCaptor<UserAccount> saved = ArgumentCaptor.forClass(UserAccount.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("poet@example.com");
        assertThat(saved.getValue().getDisplayName()).isEqualTo("Poet");
        assertThat(saved.getValue().getPasswordHash()).isNotEqualTo("a-long-enough-password");
        assertThat(encoder.matches("a-long-enough-password", saved.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void neverTouchesAnExistingAccount() {
        when(users.count()).thenReturn(1L);

        run(new OwnerProperties("poet@example.com", "a-long-enough-password", "Poet"));

        verify(users, never()).save(any());
    }

    @Test
    void doesNothingWithoutCredentials() {
        when(users.count()).thenReturn(0L);

        run(new OwnerProperties("", "", "Writer"));

        verify(users, never()).save(any());
    }

    @Test
    void rejectsShortPasswords() {
        when(users.count()).thenReturn(0L);

        assertThatThrownBy(() -> run(new OwnerProperties("poet@example.com", "short", "Poet")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("12");
        verify(users, never()).save(any());
    }
}
