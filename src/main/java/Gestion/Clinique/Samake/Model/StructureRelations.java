package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.stereotype.Component;
import org.springframework.security.access.AccessDeniedException;

/**
 * Vérifie que chaque relation d'une entité appartient à la même structure.
 * Hibernate crée lui-même l'instance de cet écouteur, sans injection Spring : l'EntityManager partagé
 * (un proxy lié à la transaction courante) est donc conservé dans un champ statique par le bean Spring.
 * La fabrique est lue au premier usage : la demander au démarrage créerait une boucle (Hibernate construit
 * cet écouteur pendant qu'il construit lui-même la fabrique).
 */
@Component
public class StructureRelations {
    private static volatile ObjectProvider<EntityManagerFactory> fabriques;
    private static volatile EntityManager partage;

    public StructureRelations(ObjectProvider<EntityManagerFactory> fabriques) { StructureRelations.fabriques = fabriques; }

    private static EntityManager manager() {
        EntityManager manager = partage;
        if (manager == null && fabriques != null) {
            manager = SharedEntityManagerCreator.createSharedEntityManager(fabriques.getObject());
            partage = manager;
        }
        return manager;
    }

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
                    EntityManager manager = manager();
                    if (manager == null) throw new IllegalStateException("Vérification de structure indisponible.");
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
