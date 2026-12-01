package fr.enimaloc.catapult.domain.dryrun;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A member's right to put themself back in dry run: they switched off the one an admin had put them in. It exists
 * only until they use it, or until an admin switches their dry run on or off.
 */
@Entity
@Table(name = "member_dry_run_grant")
@Getter
@Setter
public class MemberDryRunGrant {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** The admin who had switched the dry run on (no foreign key, as {@link MemberDryRun#getEnabledBy()}). */
    @Column(name = "granted_by")
    private UUID grantedBy;

    /** When the member switched it off, which is when they got the right. */
    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;
}
