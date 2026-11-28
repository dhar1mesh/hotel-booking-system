package com.rupeek.hotelbooking.infrastructure.persistence;

import com.rupeek.hotelbooking.domain.exception.DuplicateResourceException;
import com.rupeek.hotelbooking.domain.model.OwnerAccount;
import com.rupeek.hotelbooking.domain.port.OwnerAccountRepository;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryOwnerAccountRepository implements OwnerAccountRepository {

    private final ConcurrentHashMap<String, OwnerAccount> byId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> idByEmail = new ConcurrentHashMap<>();

    @Override
    public OwnerAccount save(OwnerAccount owner) {
        String existingId = idByEmail.putIfAbsent(owner.getEmail(), owner.getId());
        if (existingId != null && !existingId.equals(owner.getId())) {
            throw new DuplicateResourceException("Owner already registered with email: " + owner.getEmail());
        }
        byId.put(owner.getId(), owner);
        return owner;
    }

    @Override
    public Optional<OwnerAccount> findById(String ownerId) {
        return Optional.ofNullable(byId.get(ownerId));
    }

    @Override
    public Optional<OwnerAccount> findByEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        String id = idByEmail.get(email.trim().toLowerCase());
        return id == null ? Optional.empty() : findById(id);
    }

    @Override
    public List<OwnerAccount> findAll() {
        return List.copyOf(byId.values());
    }
}
