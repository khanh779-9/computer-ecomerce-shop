package com.techzone.identity.application;

import com.techzone.identity.domain.exception.AccountLockedException;
import com.techzone.identity.domain.exception.AccountNotFoundException;
import com.techzone.identity.domain.exception.EmailAlreadyRegisteredException;
import com.techzone.identity.domain.exception.InvalidCredentialsException;
import com.techzone.identity.domain.model.AccountType;
import com.techzone.identity.domain.model.IdentityAccount;
import com.techzone.identity.domain.model.NewCustomerAccount;
import com.techzone.identity.domain.port.PasswordHasher;
import com.techzone.identity.domain.port.TokenIssuer;
import com.techzone.identity.domain.repository.IdentityAccountRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Application use cases for login, registration and profile reads. This class
 * intentionally has no Spring or persistence annotations.
 */
public final class IdentityAuthService {

    public static final String SCOPE_INTERNAL = "internal";
    public static final String SCOPE_EXTERNAL = "external";

    private static final String CUSTOMER_ROLE = "CUSTOMER";
    private static final String DEFAULT_TIER = "Bạc";
    private static final int WELCOME_POINTS = 100;

    private final IdentityAccountRepository repository;
    private final PasswordHasher passwordHasher;
    private final TokenIssuer tokenIssuer;
    private final Clock clock;

    public IdentityAuthService(
            IdentityAccountRepository repository,
            PasswordHasher passwordHasher,
            TokenIssuer tokenIssuer,
            Clock clock
    ) {
        this.repository = repository;
        this.passwordHasher = passwordHasher;
        this.tokenIssuer = tokenIssuer;
        this.clock = clock;
    }

    public AuthResult login(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            throw new InvalidCredentialsException("Email hoặc mật khẩu không chính xác");
        }

        IdentityAccount internal = repository.findInternalByEmail(email).orElse(null);
        if (internal != null) {
            if ("LOCKED".equalsIgnoreCase(internal.status())) {
                throw new AccountLockedException("Tài khoản đã bị khóa. Vui lòng liên hệ quản trị viên.");
            }
            if (internal.passwordHash() == null
                    || !passwordHasher.matches(password, internal.passwordHash())) {
                throw new InvalidCredentialsException("Email hoặc mật khẩu không chính xác");
            }
            Instant now = clock.instant();
            repository.updateInternalLastLogin(internal.id(), now);
            IdentityAccount updated = internal.withLastLoginAt(now);
            String token = tokenIssuer.issue(
                    updated.id(),
                    updated.email(),
                    resolveRole(updated),
                    SCOPE_INTERNAL
            );
            return new AuthResult(token, toProfile(updated));
        }

        IdentityAccount customer = repository.findCustomerByEmail(email)
                .orElseThrow(() -> new InvalidCredentialsException("Email hoặc mật khẩu không chính xác"));
        if (customer.passwordHash() == null
                || !passwordHasher.matches(password, customer.passwordHash())) {
            throw new InvalidCredentialsException("Email hoặc mật khẩu không chính xác");
        }
        String token = tokenIssuer.issue(
                customer.id(),
                customer.email(),
                CUSTOMER_ROLE,
                SCOPE_EXTERNAL
        );
        return new AuthResult(token, toProfile(customer));
    }

    public AuthResult register(String email, String password, String fullName, String phone) {
        if (repository.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException("Email đã được đăng ký trong hệ thống");
        }
        NewCustomerAccount account = new NewCustomerAccount(
                email,
                passwordHasher.encode(password),
                fullName,
                phone,
                DEFAULT_TIER,
                WELCOME_POINTS,
                clock.instant()
        );
        IdentityAccount saved = repository.createCustomer(account);
        String token = tokenIssuer.issue(
                saved.id(),
                saved.email(),
                CUSTOMER_ROLE,
                SCOPE_EXTERNAL
        );
        return new AuthResult(token, toProfile(saved));
    }

    public AccountProfile getProfile(Long accountId, String scope) {
        if (accountId == null) {
            throw new AccountNotFoundException("Không tìm thấy thông tin tài khoản");
        }
        if (SCOPE_INTERNAL.equals(scope)) {
            IdentityAccount internal = repository.findInternalById(accountId)
                    .orElseThrow(() -> new AccountNotFoundException(
                            "Không tìm thấy thông tin tài khoản nội bộ"));
            return toProfile(internal);
        }
        if (SCOPE_EXTERNAL.equals(scope)) {
            IdentityAccount customer = repository.findCustomerById(accountId)
                    .orElseThrow(() -> new AccountNotFoundException(
                            "Không tìm thấy thông tin tài khoản"));
            return toProfile(customer);
        }
        // Legacy tokens without scope keep the previous fallback behaviour.
        IdentityAccount internal = repository.findInternalById(accountId).orElse(null);
        if (internal != null) {
            return toProfile(internal);
        }
        IdentityAccount customer = repository.findCustomerById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy thông tin tài khoản"));
        return toProfile(customer);
    }

    public AccountProfile lookupCustomer(Long customerId) {
        if (customerId == null) {
            throw new AccountNotFoundException("Không tìm thấy thông tin tài khoản");
        }
        IdentityAccount customer = repository.findCustomerById(customerId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy khách hàng ID: " + customerId));
        return toProfile(customer);
    }

    public AccountProfile lookupCustomerByEmail(String email) {
        String normalized = email == null ? "" : email.trim();
        if (normalized.isEmpty()) {
            throw new AccountNotFoundException("Không tìm thấy khách hàng");
        }
        IdentityAccount customer = repository.findCustomerByEmail(normalized)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy khách hàng với email: " + normalized));
        return toProfile(customer);
    }

    /** Legacy admin lookup: internal users first, then customers. */
    public AccountProfile getProfile(Long accountId) {
        if (accountId == null) {
            throw new AccountNotFoundException("Không tìm thấy thông tin tài khoản");
        }
        IdentityAccount internal = repository.findInternalById(accountId).orElse(null);
        if (internal != null) {
            return toProfile(internal);
        }
        IdentityAccount customer = repository.findCustomerById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy thông tin tài khoản"));
        return toProfile(customer);
    }

    /** Legacy lookup by email: internal users first, then customers. */
    public AccountProfile getProfileByEmail(String email) {
        String normalized = email == null ? "" : email.trim();
        if (normalized.isEmpty()) {
            throw new AccountNotFoundException("Không tìm thấy tài khoản");
        }
        IdentityAccount internal = repository.findInternalByEmail(normalized).orElse(null);
        if (internal != null) {
            return toProfile(internal);
        }
        IdentityAccount customer = repository.findCustomerByEmail(normalized)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy tài khoản với email: " + normalized));
        return toProfile(customer);
    }

    public List<AccountProfile> listEmployees() {
        return repository.listInternal().stream().map(this::toProfile).toList();
    }

    public AccountProfile createEmployee(EmployeeCommand command) {
        String email = normalizedEmail(command.email());
        if (repository.existsByEmail(email)) {
            throw new IllegalStateException("Email đã được sử dụng trong hệ thống");
        }
        if (command.password() == null || command.password().length() < 6) {
            throw new IllegalArgumentException("Mật khẩu phải có tối thiểu 6 ký tự");
        }
        String fullName = requiredFullName(command.fullName());
        String role = normalizedRole(command.role(), "STAFF");
        IdentityAccount created = repository.createInternal(
                email,
                passwordHasher.encode(command.password()),
                fullName,
                command.phone(),
                role,
                clock.instant());
        return toProfile(created);
    }

    public AccountProfile updateEmployee(Long id, EmployeeCommand command) {
        if (id == null) {
            throw new AccountNotFoundException("Không tìm thấy nhân viên");
        }
        IdentityAccount current = repository.findInternalById(id)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy nhân viên ID: " + id));
        String email = normalizedEmail(command.email());
        if (!current.email().equalsIgnoreCase(email) && repository.existsByEmail(email)) {
            throw new IllegalStateException("Email đã được sử dụng trong hệ thống");
        }
        String fullName = requiredFullName(command.fullName());
        String role = command.role() != null && !command.role().isBlank()
                ? command.role().trim().toUpperCase()
                : current.role();
        String passwordHash = null;
        if (command.password() != null && !command.password().isBlank()) {
            if (command.password().length() < 6) {
                throw new IllegalArgumentException("Mật khẩu phải có tối thiểu 6 ký tự");
            }
            passwordHash = passwordHasher.encode(command.password());
        }
        IdentityAccount updated = repository.updateInternal(
                id, email, fullName, command.phone(), role, passwordHash);
        return toProfile(updated);
    }

    public AccountProfile setEmployeeStatus(Long id, String status) {
        if (id == null) {
            throw new AccountNotFoundException("Không tìm thấy nhân viên");
        }
        repository.findInternalById(id)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy nhân viên ID: " + id));
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!"ACTIVE".equals(normalized) && !"LOCKED".equals(normalized)) {
            throw new IllegalArgumentException(
                    "Trạng thái không hợp lệ (cho phép: ACTIVE, LOCKED)");
        }
        return toProfile(repository.updateInternalStatus(id, normalized));
    }

    public void deleteEmployee(Long id) {
        if (id == null || !repository.existsInternalById(id)) {
            throw new AccountNotFoundException("Không tìm thấy nhân viên ID: " + id);
        }
        repository.deleteInternal(id);
    }

    private String normalizedEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Nhập email");
        }
        return email.trim().toLowerCase();
    }

    private String requiredFullName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Nhập họ tên");
        }
        return fullName.trim();
    }

    private String normalizedRole(String role, String fallback) {
        return role != null && !role.isBlank() ? role.trim().toUpperCase() : fallback;
    }

    public AccountProfile awardCustomerPoints(Long customerId, int delta) {
        if (customerId == null) {
            throw new AccountNotFoundException("Không tìm thấy thông tin tài khoản");
        }
        repository.findCustomerById(customerId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Không tìm thấy khách hàng ID: " + customerId));
        repository.adjustCustomerPoints(customerId, delta);
        return lookupCustomer(customerId);
    }

    private String resolveRole(IdentityAccount account) {
        return account.role() != null ? account.role() : CUSTOMER_ROLE;
    }

    private AccountProfile toProfile(IdentityAccount account) {
        boolean internal = account.type() == AccountType.INTERNAL;
        return new AccountProfile(
                account.id(),
                account.email(),
                account.fullName(),
                account.phone(),
                account.membershipTier() != null ? account.membershipTier() : DEFAULT_TIER,
                account.points() != null ? account.points() : 0,
                account.avatar(),
                internal ? resolveRole(account) : CUSTOMER_ROLE,
                internal ? account.status() : null,
                internal ? account.lastLoginAt() : null,
                account.createdAt()
        );
    }
}
