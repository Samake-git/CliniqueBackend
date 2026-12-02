package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import org.springframework.stereotype.Component;
import org.springframework.security.access.AccessDeniedException;

@Component
public class StructureRelations {
    @PersistenceContext private EntityManager manager;

    @PrePersist
    @PreUpdate
    public void verify(StructureEntity entity) {
        if (entity.getTenantId() != null) entity.verifyStructure();
        for (Class<?> type = entity.getClass(); type != null && type != StructureEntity.class; type = type.getSuperclass()) {
            for (var field : type.getDeclaredFields()) {
                if (!field.isAnnotationPresent(ManyToOne.class) && !field.isAnnotationPresent(OneToOne.class)) continue;
                try {
                    field.setAccessible(true);
                    if (!(field.get(entity) instanceof StructureEntity related)) continue;
                    if (related.getTenantId() != null) { related.verifyStructure(); continue; }
                    Object id = manager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(related);
                    if (id == null || id instanceof Number number && number.longValue() == 0) continue;
                    Object stored = manager.find(field.getType(), id);
                    if (!(stored instanceof StructureEntity owned)) throw new AccessDeniedException("Relation introuvable.");
                    owned.verifyStructure();
                    field.set(entity, owned);
                } catch (IllegalAccessException exception) {
                    throw new IllegalStateException("Vérification de structure impossible", exception);
                }
            }
        }
    }
}
