package fr.enimaloc.catapult.repository.dryrun;

import fr.enimaloc.catapult.domain.dryrun.MemberDryRunGrant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface MemberDryRunGrantRepository extends JpaRepository<MemberDryRunGrant, UUID> {
}
