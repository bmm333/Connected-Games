package com.connectedgames.stats.application;

import java.util.Set;

import com.connectedgames.stats.domain.TenantId;

public sealed interface TenantScope {

    record All() implements TenantScope {
    }

    record Of(Set<TenantId> tenants) implements TenantScope {
        public Of {
            tenants = Set.copyOf(tenants);
            if (tenants.isEmpty()) {
                throw new IllegalArgumentException("A scope of tenants needs at least one tenant");
            }
        }
    }
}
