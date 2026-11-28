package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.OwnerAccount;

import java.util.List;
import java.util.Optional;

public interface OwnerAccountRepository {

    OwnerAccount save(OwnerAccount owner);

    Optional<OwnerAccount> findById(String ownerId);

    Optional<OwnerAccount> findByEmail(String email);

    List<OwnerAccount> findAll();
}
