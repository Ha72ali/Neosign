
package com.neotecx.neosign.membership;

import com.neotecx.neosign.tenant.Tenant;
import com.neotecx.neosign.user.User;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
    name = "tenant_memberships",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_tenant_memberships_tenant_user",
        columnNames = {"tenant_id", "user_id"}
    )
)
public class TenantMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MembershipStatus status = MembershipStatus.INVITED;

    @Column(name = "joined_at", insertable = false, updatable = false)
    private Instant joinedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private Instant updatedAt;

    protected TenantMembership() {
    }

    public TenantMembership(Tenant tenant, User user) {
        this.tenant = tenant;
        this.user = user;
        this.status = MembershipStatus.INVITED;
    }

    public Long getId() {
        return id;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public User getUser() {
        return user;
    }

    public MembershipStatus getStatus() {
        return status;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void updateStatus(MembershipStatus status) {
        this.status = status;
    }
}
