package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:isolation;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class TenantIsolationTest {
    @Autowired EntityManagerFactory factory;

    @Test
    void missingStructureContextFailsClosed() {
        StructureContext.clear();
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
            new org.springframework.web.context.request.ServletRequestAttributes(new org.springframework.mock.web.MockHttpServletRequest()));
        try {
            assertThrows(IllegalStateException.class, StructureContext::id);
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void listsIdentifiersAndRelationsCannotCrossStructures() {
        StructureContext.set(2);
        var other = factory.createEntityManager();
        other.getTransaction().begin();
        Departement department = new Departement();
        other.persist(department);
        other.getTransaction().commit();
        Object id = factory.getPersistenceUnitUtil().getIdentifier(department);
        other.close();
        StructureContext.set(1);
        var current = factory.createEntityManager();
        try {
            assertEquals(0L, current.createQuery("select count(d) from Departement d", Long.class).getSingleResult());
            // L'enregistrement d'une autre structure reste invisible : refus (Hibernate 6) ou absence (Hibernate 7).
            Object trouve;
            try { trouve = current.find(Departement.class, id); } catch (RuntimeException refuse) { trouve = null; }
            org.junit.jupiter.api.Assertions.assertNull(trouve);
        } finally { current.close(); StructureContext.clear(); }
        StructureContext.set(1);
        var writes = factory.createEntityManager();
        try {
            writes.getTransaction().begin();
            Utilisateur user = new Utilisateur();
            user.setDepartement(department);
            assertThrows(RuntimeException.class, () -> { writes.persist(user); writes.flush(); });
        } finally {
            if (writes.getTransaction().isActive()) writes.getTransaction().rollback();
            writes.close(); StructureContext.clear();
        }
    }
}
