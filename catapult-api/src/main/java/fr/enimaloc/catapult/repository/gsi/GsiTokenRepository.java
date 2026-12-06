package fr.enimaloc.catapult.repository.gsi;

import fr.enimaloc.catapult.domain.gsi.GsiToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Keyed by the member's account id. */
public interface GsiTokenRepository extends JpaRepository<GsiToken, UUID> {

    Optional<GsiToken> findByTokenHash(String tokenHash);
}
