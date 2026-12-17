package com.techzone.identity.infrastructure.config;

import com.techzone.identity.application.AddressService;
import com.techzone.identity.application.IdentityAuthService;
import com.techzone.identity.application.SettingService;
import com.techzone.identity.domain.port.PasswordHasher;
import com.techzone.identity.domain.port.TokenIssuer;
import com.techzone.identity.domain.port.TransactionRunner;
import com.techzone.identity.domain.repository.AddressRepository;
import com.techzone.identity.domain.repository.IdentityAccountRepository;
import com.techzone.identity.domain.repository.SystemSettingRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class IdentityConfiguration {

    @Bean
    IdentityAuthService identityAuthService(
            IdentityAccountRepository repository,
            PasswordHasher passwordHasher,
            TokenIssuer tokenIssuer
    ) {
        return new IdentityAuthService(repository, passwordHasher, tokenIssuer, Clock.systemUTC());
    }

    @Bean
    AddressService addressService(
            AddressRepository repository,
            IdentityAccountRepository accounts,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new AddressService(repository, accounts, transactions, clock);
    }

    @Bean
    SettingService settingService(SystemSettingRepository repository, Clock clock) {
        return new SettingService(repository, clock);
    }

    @Bean
    Clock identityClock() {
        return Clock.systemUTC();
    }
}
