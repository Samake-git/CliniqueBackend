package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Caisse.CaisseCentraleService;
import Gestion.Clinique.Samake.Depense.Depense;
import Gestion.Clinique.Samake.Maternite.Grossesse;
import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import Gestion.Clinique.Samake.Service.StructureAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * « À traiter » du tableau de bord : seulement ce que la personne connectée a le droit de voir, dans les modules actifs
 * de sa structure. Un médecin ne compte que ses propres demandes de laboratoire.
 */
@RestController
@RequestMapping("/api/tableau-de-bord")
@Gestion.Clinique.Samake.config.Acces(Gestion.Clinique.Samake.config.Acces.Perimetre.ABONNEMENT_ACTIF)
@Transactional(readOnly = true)
public class ATraiterController {
    private static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");

    private final StructureAccess structures;
    private final CaisseCentraleService caisse;
    private final Gestion.Clinique.Samake.Service.ResultatsLaboratoirePatient reglement;
    @org.springframework.beans.factory.annotation.Autowired
    private Gestion.Clinique.Samake.Vaccination.VaccinationService vaccination;
    @org.springframework.beans.factory.annotation.Autowired
    private Gestion.Clinique.Samake.Service.PharmacieService pharmacie;
    @org.springframework.beans.factory.annotation.Autowired
    private Gestion.Clinique.Samake.Soins.SoinsService soins;
    @PersistenceContext
    private EntityManager em;

    public ATraiterController(StructureAccess structures, CaisseCentraleService caisse,
                              Gestion.Clinique.Samake.Service.ResultatsLaboratoirePatient reglement) {
        this.structures = structures;
        this.caisse = caisse;
        this.reglement = reglement;
    }

    /** {@code ton} : info, attention ou urgent ; {@code lien} : l'écran où traiter. */
    public record Carte(String cle, String titre, long valeur, String detail, String lien, String icone, String ton) {}

    @GetMapping("/a-traiter")
    public List<Carte> aTraiter(@AuthenticationPrincipal Utilisateur moi) {
        if (moi == null || moi.getTenantId() == null || moi.getTenantId() <= 0 || moi.getRoleType() == null
            || "PATIENT".equals(moi.getRoleType().getNom()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        Set<String> droits = Set.copyOf(structures.permissions(moi));
        LocalDate aujourdhui = LocalDate.now(BAMAKO);
        List<Carte> cartes = new ArrayList<>();

        if (droits.contains("ACCUEIL.READ")) ajouter(cartes, () -> {
            // Même chiffre que l'écran Accueil, qui s'ouvre sur la journée ; les tickets oubliés des autres jours sont signalés à part.
            var debut = java.util.Date.from(aujourdhui.atStartOfDay(BAMAKO).toInstant());
            long n = em.createQuery("select count(t) from Ticket t where lower(t.etat) = 'en attente' and t.dateCreation >= :debut", Long.class)
                .setParameter("debut", debut).getSingleResult();
            long anciens = compter("select count(t) from Ticket t where lower(t.etat) = 'en attente'") - n;
            return new Carte("tickets", "Patients en attente", n, anciens > 0 ? "Aujourd’hui · " + anciens + " ancien(s) ticket(s) jamais traité(s)"
                    : n == 0 ? "Personne n’attend à l’accueil." : "Tickets du jour à prendre en charge",
                "/tickets", "groups", n >= 10 ? "attention" : "info");
        });
        if (droits.contains("CAISSE.READ")) ajouter(cartes, () -> {
            var file = caisse.impayes();
            long n = file.patients();
            return new Carte("impayes", "Patients qui doivent", n,
                n == 0 ? "Tout est réglé." : String.format("%,d FCFA restent à encaisser", file.total()).replace(',', ' '),
                "/caisse", "point_of_sale", n > 0 ? "attention" : "info");
        });
        if (droits.contains("VACCINATION.READ")) ajouter(cartes, () -> {
            var suivi = vaccination.suivi(Gestion.Clinique.Samake.Vaccination.VaccinationService.Filtre.RETARD, null);
            long n = suivi.enRetard();
            return new Carte("vaccins", "Enfants en retard de vaccination", n,
                n == 0 ? "Tous les enfants suivis sont à jour." : suivi.perdus() + " perdu(s) de vue, à relancer",
                "/vaccination", "vaccines", suivi.perdus() > 0 ? "urgent" : n > 0 ? "attention" : "info");
        });
        if ("ADMIN".equals(moi.getRoleType().getNom())) ajouter(cartes, () -> {
            long n = compter("select count(s) from SessionCaisse s where s.statut = 'CLOTUREE'");
            long ecarts = compter("select count(s) from SessionCaisse s where s.statut = 'CLOTUREE' and (s.especesComptees <> s.attenduEspeces"
                + " or s.mobileDeclare <> s.encaisseMobile or s.carteDeclare <> s.encaisseCarte or s.virementDeclare <> s.encaisseVirement)");
            return new Carte("clotures", "Clôtures de caisse à viser", n,
                n == 0 ? "Toutes les clôtures sont visées." : ecarts > 0 ? ecarts + " avec un écart à examiner" : "Sans écart : à viser",
                "/caisse/clotures", "fact_check", ecarts > 0 ? "urgent" : n > 0 ? "attention" : "info");
        });
        if (droits.contains("CAISSE.CREATE") && !"ADMIN".equals(moi.getRoleType().getNom())) ajouter(cartes, () -> {
            long n = em.createQuery("select count(s) from SessionCaisse s where s.caissierId = :moi and s.statut = 'OUVERTE' and s.ouverteLe < :jour", Long.class)
                .setParameter("moi", moi.getId()).setParameter("jour", aujourdhui.atStartOfDay(BAMAKO).toInstant()).getSingleResult();
            return n == 0 ? null : new Carte("caisse-ouverte", "Caisse d’un jour précédent", n, "Clôturez-la avant de continuer",
                "/caisse", "lock_clock", "urgent");
        });
        if (droits.contains("LABORATOIRE.READ")) {
            Long prescripteur = LaboratoireService.prescripteurSeul(moi);
            if (prescripteur != null) {
                // La sage-femme n'ouvre pas les consultations : ses demandes se suivent dans le dossier de grossesse.
                String mesAnalyses = droits.contains("CONSULTATIONS.READ") ? "/consultation" : "/maternite";
                // Le médecin n'a pas d'écran laboratoire : ses analyses se suivent et s'impriment depuis ses consultations.
                ajouter(cartes, () -> {
                    long n = em.createQuery("select count(a) from Analyse a where a.user.id = :moi and a.etape in :etapes", Long.class)
                        .setParameter("moi", prescripteur)
                        .setParameter("etapes", List.of(Analyse.Etape.DEMANDEE, Analyse.Etape.PRELEVEE, Analyse.Etape.A_VALIDER)).getSingleResult();
                    return new Carte("labo-mes-demandes", "Mes analyses en cours", n, "Au laboratoire, pas encore validées", mesAnalyses, "biotech", "info");
                });
                ajouter(cartes, () -> {
                    var validees = em.createQuery("select a from Analyse a where a.user.id = :moi and a.etape = :etape and a.termineLe >= :depuis", Analyse.class)
                        .setParameter("moi", prescripteur).setParameter("etape", Analyse.Etape.VALIDEE)
                        .setParameter("depuis", java.time.Instant.now().minus(java.time.Duration.ofDays(7))).setMaxResults(300).getResultList();
                    long n = reglement.reglees(validees).size();
                    return new Carte("labo-resultats", "Résultats prêts à imprimer", n, "Validés et payés, 7 derniers jours", mesAnalyses, "print",
                        n > 0 ? "attention" : "info");
                });
            } else {
            String filtre = prescripteur == null ? "" : " and a.user.id = :moi";
            ajouter(cartes, () -> {
                long n = compterLabo("select count(a) from Analyse a where a.etape = :etape" + filtre, Analyse.Etape.DEMANDEE, prescripteur);
                return new Carte("labo-prelever", prescripteur == null ? "Prélèvements à faire" : "Mes demandes à prélever", n,
                    prescripteur == null ? "Demandes du laboratoire" : "Demandes que vous avez faites", "/laboratoire?etape=DEMANDEE", "colorize", "info");
            });
            ajouter(cartes, () -> {
                long n = compterLabo("select count(a) from Analyse a where a.etape = :etape" + filtre, Analyse.Etape.A_VALIDER, prescripteur);
                return new Carte("labo-valider", prescripteur == null ? "Résultats à valider" : "Mes résultats en validation", n,
                    "Validation biologique", "/laboratoire?etape=A_VALIDER", "fact_check", n > 0 && prescripteur == null ? "attention" : "info");
            });
            }
        }
        if (droits.contains("PHARMACIE.CREATE")) ajouter(cartes, () -> {
            long n = pharmacie.aServir().size();
            return new Carte("ordonnances", "Ordonnances à servir", n, n == 0 ? "Aucune ordonnance n’attend" : "7 derniers jours, encore rien de délivré",
                "/pharmacie", "receipt_long", n > 0 ? "attention" : "info");
        });
        if (droits.contains("PHARMACIE.READ")) ajouter(cartes, () -> {
            long n = pharmacie.nombreStockBas();
            return new Carte("stock-bas", "Médicaments presque finis", n, n == 0 ? "Aucun sous son seuil d’alerte" : "Sous le seuil d’alerte : à commander",
                "/pharmacie?onglet=alertes", "production_quantity_limits", n > 0 ? "attention" : "info");
        });
        if (droits.contains("PHARMACIE.READ")) ajouter(cartes, () -> {
            long n = em.createQuery("select count(l) from LotPharmacie l where l.disponible > 0 and l.peremption <= :limite", Long.class)
                .setParameter("limite", aujourdhui.plusDays(60)).getSingleResult();
            return new Carte("peremptions", "Lots bientôt périmés", n, "Périmés ou expirant sous 60 jours", "/pharmacie?onglet=alertes", "medication",
                n > 0 ? "attention" : "info");
        });
        if (droits.contains("SOINS.CREATE") && !"ADMIN".equals(moi.getRoleType().getNom())) ajouter(cartes, () -> {
            long n = soins.tableau(null).stream().flatMap(l -> l.prises().stream()).filter(p -> !p.siBesoin() && "EN_RETARD".equals(p.etat())).count();
            return new Carte("soins-retard", "Soins en retard", n, n == 0 ? "Tous les soins prévus sont faits" : "Heure prévue dépassée",
                "/soins?filtre=retard", "alarm", n > 0 ? "urgent" : "info");
        });
        if (droits.contains("SOINS.CREATE") && !"ADMIN".equals(moi.getRoleType().getNom())) ajouter(cartes, () -> {
            long n = compterConsignes(Gestion.Clinique.Samake.Soins.ConsigneSoin.Etat.A_ECOUTER, null, false);
            long urgentes = n == 0 ? 0 : compterConsignes(Gestion.Clinique.Samake.Soins.ConsigneSoin.Etat.A_ECOUTER, null, true);
            return new Carte("consignes", "Consignes du médecin à écouter", n,
                n == 0 ? "Aucune nouvelle consigne" : urgentes > 0 ? urgentes + " urgente(s)" : "Écoutez, puis confirmez que c’est compris",
                "/soins", "mic", urgentes > 0 ? "urgent" : n > 0 ? "attention" : "info");
        });
        if (droits.contains("SOINS.PRESCRIRE")) ajouter(cartes, () -> {
            long n = compterConsignes(Gestion.Clinique.Samake.Soins.ConsigneSoin.Etat.A_PRECISER, moi.getId(), false);
            return n == 0 ? null : new Carte("consignes-preciser", "Consignes à préciser", n, "L’équipe de soins attend votre réponse", "/soins", "mic", "urgent");
        });
        if (droits.contains("SOINS.PRESCRIRE")) ajouter(cartes, () -> {
            long n = em.createQuery("select count(c) from ConsigneSoin c where c.auteur = :moi and c.etat not in :etats and exists"
                    + " (select 1 from ConsigneSoinMessage m where m.consigne = c and m.duMedecin = false and m.luLe is null)", Long.class)
                .setParameter("moi", moi.getId()).setParameter("etats", List.of(Gestion.Clinique.Samake.Soins.ConsigneSoin.Etat.A_PRECISER,
                    Gestion.Clinique.Samake.Soins.ConsigneSoin.Etat.ANNULEE)).getSingleResult();
            return n == 0 ? null : new Carte("consignes-reponses", "Réponses de l’équipe de soins", n, "À écouter ou à lire", "/soins", "forum", "attention");
        });
        if (droits.contains("HOSPITALISATION.READ")) ajouter(cartes, () -> {
            long n = compter("select count(s) from Sejour s where s.sortieLe is null");
            long sorties = em.createQuery("select count(s) from Sejour s where s.sortieLe is null and s.sortiePrevue <= :jour", Long.class)
                .setParameter("jour", aujourdhui).getSingleResult();
            return new Carte("hospitalises", "Patients hospitalisés", n,
                sorties == 0 ? "Aucune sortie prévue aujourd’hui" : sorties + " sortie(s) prévue(s) aujourd’hui ou en retard",
                "/hospitalisation", "hotel", sorties > 0 ? "attention" : "info");
        });
        if (droits.contains("MATERNITE.READ")) ajouter(cartes, () -> {
            long n = em.createQuery("select count(g) from Grossesse g where g.statut = :statut", Long.class)
                .setParameter("statut", Grossesse.Statut.EN_COURS).getSingleResult();
            return new Carte("grossesses", "Grossesses suivies", n, "Suivis prénatals en cours", "/maternite", "pregnant_woman", "info");
        });
        if (droits.contains("RENDEZ_VOUS.READ")) {
            // Un médecin voit les siens ; l'accueil et la direction, ceux de tous.
            Long medecin = java.util.Set.of("MEDECIN", "SAGE_FEMME").contains(moi.getRoleType().getNom()) ? moi.getId() : null;
            ajouter(cartes, () -> {
                long n = em.createQuery("select count(r) from RendezVous r where r.jour = :jour and r.statut in ('En attente', 'Confirmé')"
                        + " and (:medecin is null or r.medecin.id = :medecin)", Long.class)
                    .setParameter("jour", aujourdhui).setParameter("medecin", medecin).getSingleResult();
                return new Carte("rendez-vous", medecin == null ? "Rendez-vous du jour" : "Mes rendez-vous du jour", n,
                    n == 0 ? "Personne d’autre n’est attendu aujourd’hui" : "Patients encore attendus aujourd’hui", "/emplois", "event", "info");
            });
            ajouter(cartes, () -> {
                long n = em.createQuery("select count(r) from RendezVous r where r.jour >= :jour and r.statut = 'En attente'"
                        + " and (:medecin is null or r.medecin.id = :medecin)", Long.class)
                    .setParameter("jour", aujourdhui).setParameter("medecin", medecin).getSingleResult();
                return n == 0 ? null : new Carte("rendez-vous-confirmer", "Rendez-vous à confirmer", n, "Demandés par des patients depuis leur téléphone",
                    "/emplois?vue=demandes", "event_available", "attention");
            });
        }
        if ("ADMIN".equals(moi.getRoleType().getNom())) ajouter(cartes, () -> {
            long n = em.createQuery("select count(d) from DemandeMotDePasse d where d.statut = :s", Long.class)
                .setParameter("s", Gestion.Clinique.Samake.Auth.DemandeMotDePasse.Statut.EN_ATTENTE).getSingleResult();
            return new Carte("mots-de-passe", "Mots de passe oubliés", n, n == 0 ? "Aucune demande" : "Vérifiez l’identité, puis remettez un mot de passe provisoire",
                "/mots-de-passe", "lock_reset", n > 0 ? "attention" : "info");
        });
        if (droits.contains("DEPENSES.VALIDER")) ajouter(cartes, () -> {
            long n = compterDepenses(Depense.Statut.A_VALIDER);
            return new Carte("depenses-valider", "Dépenses à valider", n, "En attente de votre décision", "/depenses?onglet=valider", "rule",
                n > 0 ? "attention" : "info");
        });
        if (droits.contains("DEPENSES.PAYER")) ajouter(cartes, () -> {
            long n = compterDepenses(Depense.Statut.VALIDEE);
            return new Carte("depenses-payer", "Dépenses à payer", n, "Validées, pas encore payées", "/depenses?onglet=payer", "payments",
                n > 0 ? "attention" : "info");
        });
        return cartes;
    }

    private long compter(String jpql) { return em.createQuery(jpql, Long.class).getSingleResult(); }

    private long compterLabo(String jpql, Analyse.Etape etape, Long prescripteur) {
        var q = em.createQuery(jpql, Long.class).setParameter("etape", etape);
        if (prescripteur != null) q.setParameter("moi", prescripteur);
        return q.getSingleResult();
    }

    private long compterConsignes(Gestion.Clinique.Samake.Soins.ConsigneSoin.Etat etat, Long auteur, boolean urgentes) {
        var q = em.createQuery("select count(c) from ConsigneSoin c where c.etat = :etat" + (auteur == null ? "" : " and c.auteur = :auteur")
            + (urgentes ? " and c.urgente = true" : ""), Long.class).setParameter("etat", etat);
        if (auteur != null) q.setParameter("auteur", auteur);
        return q.getSingleResult();
    }

    private long compterDepenses(Depense.Statut statut) {
        return em.createQuery("select count(d) from Depense d where d.statut = :statut", Long.class).setParameter("statut", statut).getSingleResult();
    }

    /** Une carte qui ne peut pas être calculée n'empêche pas les autres de s'afficher. */
    private static void ajouter(List<Carte> cartes, Supplier<Carte> carte) {
        try {
            Carte c = carte.get();
            if (c != null) cartes.add(c);
        } catch (RuntimeException ignoree) {
            // module sans données ou schéma en cours de migration : la carte est simplement omise
        }
    }
}
