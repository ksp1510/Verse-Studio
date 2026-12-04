package com.versestudio.auth.application;

import com.versestudio.auth.domain.EmailAddresses;
import com.versestudio.auth.infrastructure.UserAccountRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class VerseUserDetailsService implements UserDetailsService {

    private final UserAccountRepository users;

    public VerseUserDetailsService(UserAccountRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return users.findByEmail(EmailAddresses.normalize(username))
                .map(user -> new VerseUserPrincipal(user.getId(), user.getEmail(), user.getDisplayName(),
                        user.getPasswordHash()))
                .orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
    }
}
