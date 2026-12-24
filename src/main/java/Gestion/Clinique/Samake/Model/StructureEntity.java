package Gestion.Clinique.Samake.Model;

import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import org.hibernate.annotations.TenantId;
import org.springframework.security.access.AccessDeniedException;

@MappedSuperclass
@EntityListeners({StructureRelations.class, Gestion.Clinique.Samake.Numerotation.NumeroCharge.class})
public abstract class StructureEntity {
    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    @JsonIgnore
    private Long tenantId;

    @JsonIgnore
    public Long getTenantId() { return tenantId; }

    @PostLoad
    @PreRemove
    public void verifyStructure() {
        if (tenantId == null || tenantId != StructureContext.id()) {
            throw new AccessDeniedException("Ressource inaccessible dans cette structure.");
        }
    }

}
