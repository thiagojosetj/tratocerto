package com.tratocerto.app.security;

import com.tratocerto.app.persistence.AppUserEntity;
import com.tratocerto.app.persistence.UserRole;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Principal autenticado no Spring Security com papel explícito e vínculo ao produtor quando aplicável. */
public final class AuthenticatedUser implements UserDetails {

    private static final long serialVersionUID = 1L;

    private final String userId;
    private final String username;
    private final String passwordHash;
    private final UserRole role;
    private final String producerId;
    private final boolean enabled;

    /** Constrói principal autenticado a partir da entidade de usuário persistida. */
    public AuthenticatedUser(AppUserEntity entity) {
        Objects.requireNonNull(entity, "entity");
        this.userId = Objects.requireNonNull(entity.getId(), "id");
        this.username = Objects.requireNonNull(entity.getUsername(), "username");
        this.passwordHash = Objects.requireNonNull(entity.getPasswordHash(), "passwordHash");
        this.role = Objects.requireNonNull(entity.getRole(), "role");
        this.producerId = entity.getProducerId();
        if (this.role == UserRole.PRODUCER && (this.producerId == null || this.producerId.isBlank())) {
            throw new IllegalStateException("PRODUCER user must reference a producerId");
        }
        if (this.role == UserRole.SELLER && this.producerId != null) {
            throw new IllegalStateException("SELLER user must not reference a producerId");
        }
        this.enabled = entity.isEnabled();
    }

    public String getUserId() {
        return userId;
    }

    public UserRole getRole() {
        return role;
    }

    /** Retorna o {@code producerId} vinculado (nunca nulo para {@link UserRole#PRODUCER}). */
    public String getProducerId() {
        return producerId;
    }

    /** Exige vínculo válido de produtor para operações da área {@code /produtor/**}. */
    public String requireProducerId() {
        if (role != UserRole.PRODUCER || producerId == null) {
            throw new IllegalStateException("Authenticated principal is not bound to a producer");
        }
        return producerId;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public String toString() {
        return "AuthenticatedUser[userId=" + userId + ", role=" + role + "]";
    }
}
