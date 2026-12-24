package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.File;
import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.Ordre;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** La file de la caisse reste légère quand beaucoup de patients doivent de l'argent, sans que les chiffres ni la recherche n'en perdent. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:filecaisse;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class FileCaisseTest {
    private static final int PATIENTS = 130;
    private static Long grande, petite;
    @Autowired EntityManagerFactory fabrique;
    @Autowired CaisseCentraleService caisse;
    @Autowired JsonMapper json;
    @Autowired StructureRepository structures;

    /** Grande structure : 130 patients qui doivent chacun une visite, le patient n arrivé n minutes après le premier. Petite : un seul. */
    @BeforeEach
    void donnees() {
        if (grande == null) {
            petite = structure("Petit cabinet");
            grande = structure("Grande clinique");
            visites(petite, 1);
            visites(grande, PATIENTS);
        }
        StructureContext.set(grande);
    }

    private Long structure(String nom) {
        Structure s = new Structure();
        s.setNom(nom);
        return structures.save(s).getId();
    }

    @AfterEach
    void fin() { StructureContext.clear(); }

    private void visites(long structure, int nombre) {
        StructureContext.set(structure);
        var em = fabrique.createEntityManager();
        try {
            em.getTransaction().begin();
            MotifConsultation motif = new MotifConsultation();
            motif.setNom("Consultation");
            motif.setPrix(2000);
            em.persist(motif);
            Instant premier = Instant.now().minus(Duration.ofHours(5));
            for (int n = 1; n <= nombre; n++) {
                Patient p = new Patient();
                p.setPrenom(n == 7 ? "Fatoumata" : "Prénom" + n);
                p.setNom(n == 7 ? "Traoré" : "Nom" + n);
                p.setPhone(n == 7 ? "76 12 34 56" : null);
                p.setNumeroDossier("KY-" + (structure == grande ? "G" : "P") + "-" + n);
                em.persist(p);
                Ticket t = new Ticket();
                t.setPatient(p);
                t.setMotifConsultation(motif);
                t.setEtat("En Attente");
                em.persist(t);
                t.setDateCreation(Date.from(premier.plus(Duration.ofMinutes(n))));
            }
            em.getTransaction().commit();
        } finally { em.close(); }
    }

    private List<String> noms(File f) { return f.patients().stream().map(p -> p.patient().nom()).toList(); }

    @Test
    void lesChiffresComptentToutLeMondeMaisSeulsLesPremiersSontEnvoyes() {
        File f = caisse.file("");
        assertEquals(CaisseCentraleService.PAGE_FILE, f.patients().size());
        assertEquals(PATIENTS, f.nombre());
        assertEquals(PATIENTS, f.trouves());
        assertEquals(PATIENTS * 2000L, f.totalDu());
        assertEquals(1, f.services().size());
        assertEquals((long) PATIENTS, f.services().values().iterator().next());
        assertEquals("Prénom" + PATIENTS + " Nom" + PATIENTS, noms(f).get(0), "Le dernier arrivé est en tête.");
        assertEquals("Prénom1 Nom1", noms(caisse.file("", Ordre.ANCIEN, null, 5)).get(0));
        assertEquals(5, caisse.file("", Ordre.ANCIEN, null, 5).patients().size());
        assertEquals(PATIENTS, caisse.file("", Ordre.RECENT, null, 100_000).patients().size());

        var impayes = caisse.impayes();
        assertEquals(PATIENTS, impayes.patients());
        assertEquals(PATIENTS * 2000L, impayes.total());
    }

    @Test
    void laRechercheParcourtTouteLaFile() {
        for (String terme : List.of("traore", "FATOUMATA traoré", "Traoré Fatoumata", "76123456", "123456", "ky-g-7", "nº 7", "#7"))
            assertTrue(noms(caisse.file(terme)).contains("Fatoumata Traoré"), terme);
        File f = caisse.file("nº 7");
        assertEquals(1, f.trouves());
        assertEquals(PATIENTS, f.nombre(), "Le total de la caisse ne dépend pas de la recherche.");
        assertEquals(PATIENTS * 2000L, f.totalDu());
        // « 7 » seul : le ticket nº 7 est en tête, suivi de ceux dont le dossier contient un 7.
        assertEquals("Fatoumata Traoré", noms(caisse.file("7")).get(0));
        assertTrue(caisse.file("7").trouves() > 1);
        assertEquals(0, caisse.file("inconnu").trouves());
        assertEquals(PATIENTS, caisse.file("", Ordre.RECENT, f.services().keySet().iterator().next(), 100).trouves());
        assertEquals(0, caisse.file("", Ordre.RECENT, "Autre service", 100).trouves());
    }

    @Test
    void chaqueStructureASaFile() throws Exception {
        StructureContext.set(petite);
        File f = caisse.file("");
        assertEquals(List.of("Prénom1 Nom1"), noms(f));
        assertEquals(0, caisse.file("traore").trouves());
        // La caisse montre le numéro du ticket dans la structure, pas l'identifiant technique.
        assertEquals(1, json.readTree(json.writeValueAsString(f)).get("patients").get(0).get("dettes").get(0).get("numero").asInt());
        StructureContext.set(grande);
        var dette = json.readTree(json.writeValueAsString(caisse.file("nº 7"))).get("patients").get(0).get("dettes").get(0);
        assertEquals(7, dette.get("numero").asInt());
        assertNotEquals(7, dette.get("id").asInt());
    }
}
