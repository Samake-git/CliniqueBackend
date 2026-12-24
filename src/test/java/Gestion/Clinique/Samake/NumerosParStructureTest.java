package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Numerotation.GenreNumero;
import Gestion.Clinique.Samake.Numerotation.Numeros;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.Service.TriageService;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/** Chaque structure compte ses documents pour elle seule : 1, 2, 3… sans trou, et ne voit pas ceux des autres. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:numeros;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class NumerosParStructureTest {
    @Autowired EntityManagerFactory fabrique;
    @Autowired Numeros numeros;
    @Autowired JsonMapper json;

    @AfterEach
    void fin() { StructureContext.clear(); }

    private Ticket ticket(long structure, boolean garder) {
        StructureContext.set(structure);
        var em = fabrique.createEntityManager();
        try {
            em.getTransaction().begin();
            MotifConsultation motif = new MotifConsultation();
            motif.setNom("Consultation " + System.nanoTime());
            em.persist(motif);
            Ticket t = new Ticket();
            t.setMotifConsultation(motif);
            t.setNumero(999L); // ce que dirait un poste malveillant n'est jamais retenu
            em.persist(t);
            em.flush();
            if (garder) em.getTransaction().commit(); else em.getTransaction().rollback();
            return t;
        } finally { em.close(); }
    }

    @Test
    void chaqueStructureASaSuiteSansTrou() throws Exception {
        Ticket a1 = ticket(11, true), b1 = ticket(12, true), a2 = ticket(11, true);
        ticket(11, false); // enregistrement annulé : son numéro est rendu
        Ticket a3 = ticket(11, true), b2 = ticket(12, true);
        assertEquals(List.of(1L, 2L, 3L), List.of(a1.getNumero(), a2.getNumero(), a3.getNumero()));
        assertEquals(List.of(1L, 2L), List.of(b1.getNumero(), b2.getNumero()));

        StructureContext.set(12);
        assertEquals(b2.getId(), numeros.id(GenreNumero.TICKET, 2));
        assertNull(numeros.numero(GenreNumero.TICKET, a1.getId()), "Le ticket de l'autre structure reste inconnu.");
        var deB = json.readTree(json.writeValueAsString(new TriageService.Fiche(b2.getId(), null, "Awa", "T", false, List.of())));
        assertEquals(2, deB.get("ticketNumero").asInt());
        var deA = json.readTree(json.writeValueAsString(new TriageService.Fiche(a1.getId(), null, "Awa", "T", false, List.of())));
        assertNull(deA.get("ticketNumero"));
        assertEquals(2, json.readTree(json.writeValueAsString(b2)).get("numero").asInt());
    }

    @Test
    void deuxPostesNOntJamaisLeMemeNumero() throws Exception {
        ticket(21, true);
        try (var postes = Executors.newFixedThreadPool(4)) {
            List<Callable<Long>> demandes = java.util.stream.IntStream.range(0, 24)
                    .<Callable<Long>>mapToObj(i -> () -> { try { return ticket(21, true).getNumero(); } finally { StructureContext.clear(); } }).toList();
            var recus = new TreeSet<Long>();
            for (var f : postes.invokeAll(demandes)) recus.add(f.get());
            assertEquals(24, recus.size());
            assertEquals(2L, recus.first());
            assertEquals(25L, recus.last());
        }
    }
}
