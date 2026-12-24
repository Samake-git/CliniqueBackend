package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Caisse.CaisseCentraleService;
import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.DemandeEncaissement;
import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.LigneDemandee;
import Gestion.Clinique.Samake.Caisse.SourceDu;
import Gestion.Clinique.Samake.Depense.Depense;
import Gestion.Clinique.Samake.Depense.DepenseService;
import Gestion.Clinique.Samake.Maternite.MaterniteService;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.Vaccination.VaccinationService;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Plusieurs postes font la même chose au même instant, ou le réseau renvoie une demande encore en cours : une seule grossesse
 * ouverte, un seul vaccin noté, une dépense payée une fois, un seul reçu.
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:memeinstant;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class MemeInstantTest {
    private static final int POSTES = 6;
    @Autowired EntityManagerFactory fabrique;
    @Autowired StructureRepository structures;
    @Autowired MaterniteService maternite;
    @Autowired VaccinationService vaccination;
    @Autowired DepenseService depenses;
    @Autowired CaisseCentraleService caisse;
    private long clinique;
    private Utilisateur auteur;

    @BeforeEach
    void clinique() {
        Structure s = new Structure();
        s.setNom("Clinique " + UUID.randomUUID());
        clinique = structures.save(s).getId();
        StructureContext.set(clinique);
        auteur = new Utilisateur();
        auteur.setPrenom("Awa");
        auteur.setNom("Diarra");
        auteur.setUsername("awa-" + UUID.randomUUID());
        enregistrer(auteur);
    }

    @AfterEach
    void fin() { StructureContext.clear(); }

    private <T> T enregistrer(T objet) {
        var em = fabrique.createEntityManager();
        try {
            em.getTransaction().begin();
            em.persist(objet);
            em.getTransaction().commit();
            return objet;
        } finally { em.close(); }
    }

    private Patient patient(String sexe, LocalDate naissance) {
        Patient p = new Patient();
        p.setPrenom("Fanta");
        p.setNom("Koné");
        p.setSexe(sexe);
        p.setDateNaissance(naissance);
        return enregistrer(p);
    }

    /** Six postes partent au même signal ; renvoie les réussites, et vérifie que les autres reçoivent un refus clair. */
    private <T> List<T> ensemble(Callable<T> geste) throws Exception {
        CountDownLatch signal = new CountDownLatch(1);
        List<T> reussites = new ArrayList<>();
        try (var postes = Executors.newFixedThreadPool(POSTES)) {
            List<Future<T>> envois = new ArrayList<>();
            for (int i = 0; i < POSTES; i++) envois.add(postes.submit(() -> {
                StructureContext.set(clinique);
                try {
                    signal.await();
                    return geste.call();
                } finally { StructureContext.clear(); }
            }));
            signal.countDown();
            for (Future<T> envoi : envois) {
                try {
                    reussites.add(envoi.get());
                } catch (ExecutionException e) {
                    assertEquals(409, assertInstanceOf(ResponseStatusException.class, e.getCause(), String.valueOf(e.getCause())).getStatusCode().value());
                }
            }
        }
        return reussites;
    }

    @Test
    void uneSeuleGrossesseEnCours() throws Exception {
        Patient mere = patient("F", LocalDate.of(1998, 5, 2));
        var fiche = new MaterniteService.FicheGrossesse(mere.getId(), LocalDate.now().minusWeeks(20), null, BigDecimal.ONE, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), null, List.of(), null, null, null);
        assertEquals(1, ensemble(() -> maternite.ouvrir(fiche, auteur)).size());
        assertEquals(1, maternite.dePatiente(mere.getId()).size());
    }

    @Test
    void unVaccinNEstNoteQuUneFois() throws Exception {
        Patient enfant = patient("M", LocalDate.now().minusDays(20));
        var bcg = new VaccinationService.SaisieDose("BCG", LocalDate.now(), "LOT-1", null, null, null, false, null, null, null);
        assertEquals(1, ensemble(() -> vaccination.enregistrer(enfant.getId(), bcg, auteur)).size());
    }

    @Test
    void uneDepenseNEstEnregistreeEtPayeeQuUneFois() throws Exception {
        Long categorie = depenses.categories().getFirst().id();
        Long loyer = depenses.creerRecurrente(new DepenseService.DemandeRecurrente("Loyer", categorie, null, 150_000L, null, 5, true)).id();
        var enregistrees = ensemble(() -> depenses.enregistrerRecurrente(loyer, auteur));
        assertEquals(1, enregistrees.size(), "Le loyer du mois n'est enregistré qu'une fois.");
        Long depense = enregistrees.getFirst().id();
        var paiement = new DepenseService.DemandePaiement(Depense.ModePaiement.ESPECES, null);
        if (depenses.detail(depense).statut() == Depense.Statut.A_VALIDER) {
            Utilisateur directeur = new Utilisateur();
            directeur.setUsername("dir-" + UUID.randomUUID());
            enregistrer(directeur);
            assertEquals(1, ensemble(() -> depenses.valider(depense, directeur)).size());
        }
        assertEquals(1, ensemble(() -> depenses.payer(depense, paiement, auteur)).size());
    }

    @Test
    void unEncaissementRenvoyeDonneLeMemeRecu() throws Exception {
        Patient patient = patient("F", LocalDate.of(1990, 1, 1));
        MotifConsultation motif = new MotifConsultation();
        motif.setNom("Consultation");
        motif.setPrix(2000);
        enregistrer(motif);
        Ticket ticket = new Ticket();
        ticket.setPatient(patient);
        ticket.setMotifConsultation(motif);
        ticket.setEtat("En Attente");
        enregistrer(ticket);
        var ligne = List.of(new LigneDemandee(SourceDu.VISITE, ticket.getId(), BigDecimal.valueOf(2000)));

        // Le réseau est lent : le poste renvoie le même encaissement avant d'avoir la réponse.
        var renvoi = new DemandeEncaissement(ReglementFacture.Mode.ESPECES, UUID.randomUUID(), null, null, ligne);
        var recus = ensemble(() -> caisse.encaisser(patient.getId(), renvoi, auteur).id());
        assertEquals(POSTES, recus.size(), "Chaque renvoi reçoit une réponse, jamais « l'opération n'a pas été faite ».");
        assertEquals(1, new HashSet<>(recus).size(), "C'est toujours le même reçu.");
        assertEquals(0, caisse.situation(patient.getId()).totalDu());

        // Le même reçu annulé par deux personnes : la dette revient une seule fois, et une seule caisse a été ouverte.
        ensemble(() -> caisse.annuler(recus.getFirst(), new Gestion.Clinique.Samake.Service.FacturationService.Annulation("Erreur"), auteur.getId()));
        assertEquals(2000, caisse.situation(patient.getId()).totalDu());
        var em = fabrique.createEntityManager();
        try {
            assertEquals(1L, em.createQuery("select count(s) from SessionCaisse s where s.caissierId = :moi", Long.class)
                    .setParameter("moi", auteur.getId()).getSingleResult());
        } finally { em.close(); }
    }
}
