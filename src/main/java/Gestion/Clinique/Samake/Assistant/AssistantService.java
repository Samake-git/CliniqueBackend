package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Diagnostic;
import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Guide;
import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Question;
import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.EntreeInvalide;
import Gestion.Clinique.Samake.Assistant.WorkflowStateMachine.Issue;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.StructureAccess;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Point d'entrée de l'assistant : identifie l'appelant, applique la limite de débit, délègue à la machine à états,
 * mesure la durée et journalise sans donnée sensible. Le journal applicatif (SLF4J) et la table journal_assistant
 * ne reçoivent que des identifiants internes, l'intention, le statut, la confiance, la durée et des types d'entités.
 */
@Service
@RequiredArgsConstructor
public class AssistantService {
    private static final Logger LOG = LoggerFactory.getLogger(AssistantService.class);
    private static final long DUREE_ALERTE_MS = 2_000;
    private static final List<String> IDENTIFIANTS_JOURNAL = List.of("ticketId", "patientId", "depenseId", "retour", "utilisateurId", "motifId");

    private final WorkflowStateMachine machine;
    private final LimiteurDebit limiteur;
    private final StructureAccess structures;
    private final JournalAssistantRepository journal;
    private final CollecteurAudit collecteur;
    private final ClinicAuditEngine moteur;
    private final SessionsAssistant sessions;

    public static class TropDeRequetes extends RuntimeException {
        public TropDeRequetes() { super("Trop de demandes en peu de temps. Patientez une minute."); }
    }

    public static class EchecAssistant extends RuntimeException {
        public EchecAssistant() { super("L'assistant ne peut pas confirmer le résultat. Vérifiez l'état dans l'écran habituel avant de réessayer."); }
    }

    public Reponse traiter(Demande demande) {
        Contexte u = contexte();
        limiter(u);
        long debut = System.nanoTime();
        try {
            Issue issue = machine.traiter(u, demande == null ? new Demande(null, null, null, null) : demande);
            tracer(u, issue.intentionJournal(), issue.statut(), issue.confiance(), debut,
                issue.entites() == null ? "" : String.join(",", issue.entites().types()), objetsJournal(issue),
                issue.entites() != null && issue.entites().suspect());
            return issue.reponse();
        } catch (EntreeInvalide e) {
            tracer(u, null, "ENTREE_INVALIDE", null, debut, "", false);
            throw e;
        } catch (RuntimeException e) {
            // Jamais la pile d'appels ni le message (qui peut citer une donnée) : seulement le type d'erreur.
            tracer(u, null, "ERREUR", null, debut, e.getClass().getSimpleName(), false);
            throw new EchecAssistant();
        }
    }

    public List<Question> questionsAudit() {
        direction();
        return moteur.questions(collecteur.collecter());
    }

    public Diagnostic audit(Map<String, String> declarations) {
        Contexte u = direction();
        limiter(u);
        long debut = System.nanoTime();
        DonneesAudit donnees = collecteur.collecter();
        Set<String> codes = new HashSet<>();
        moteur.questions(donnees).forEach(q -> codes.add(q.code()));
        Map<String, EntityExtractor.Reponse> reponses = new HashMap<>();
        if (declarations != null) {
            if (declarations.size() > 40) throw new EntreeInvalide("Trop de réponses.");
            declarations.forEach((code, valeur) -> {
                if (!codes.contains(code)) throw new EntreeInvalide("Question inconnue.");
                try {
                    reponses.put(code, EntityExtractor.Reponse.valueOf(valeur));
                } catch (IllegalArgumentException | NullPointerException e) {
                    throw new EntreeInvalide("Réponse attendue : OUI, NON ou NE_SAIT_PAS.");
                }
            });
        }
        Diagnostic d = moteur.evaluer(donnees, reponses);
        tracer(u, Intention.CLINIC_AUDIT, "TERMINE", null, debut, "reponses:" + reponses.size(), false);
        return d;
    }

    public Guide guide() {
        Contexte u = direction();
        long debut = System.nanoTime();
        Guide g = moteur.guide(collecteur.collecter());
        tracer(u, Intention.PROMOTER_GUIDE, "TERMINE", null, debut, "", false);
        return g;
    }

    /** Indicateurs de fonctionnement : volumes et durées par intention, entrées suspectes, mémoire de la JVM. */
    /** Raison d'un avis négatif : un code fermé, jamais de texte libre (pas de données patient dans le journal). */
    public record Avis(String intention, String raison) {}
    static final Set<String> RAISONS = Set.of("MAUVAIS_ECRAN", "A_REPETER", "PAS_COMPRIS", "AUTRE");

    public void avis(Avis avis) {
        Contexte u = contexte();
        limiter(u);
        String raison = avis != null && avis.raison() != null && RAISONS.contains(avis.raison()) ? avis.raison() : "AUTRE";
        Intention intention = null;
        if (avis != null && avis.intention() != null)
            try { intention = Intention.valueOf(avis.intention()); } catch (IllegalArgumentException ignoree) { /* intention inconnue */ }
        tracer(u, intention, "AVIS_" + raison, null, System.nanoTime(), "", false);
    }

    public void oublier() {
        Contexte u = contexte();
        sessions.retirer(sessions.obtenir(u.cle()));
    }

    public Map<String, Object> statistiques(int jours) {
        direction();
        Instant depuis = Instant.now().minus(Math.max(1, Math.min(jours, 365)), ChronoUnit.DAYS);
        List<Map<String, Object>> lignes = new ArrayList<>();
        for (Object[] l : journal.statistiques(depuis)) {
            Map<String, Object> ligne = new LinkedHashMap<>();
            ligne.put("intention", l[0]);
            ligne.put("statut", l[1]);
            ligne.put("nombre", l[2]);
            ligne.put("dureeMoyenneMs", l[3] == null ? 0 : Math.round(((Number) l[3]).doubleValue()));
            ligne.put("dureeMaxMs", l[4]);
            lignes.add(ligne);
        }
        Runtime jvm = Runtime.getRuntime();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("depuis", depuis.toString());
        r.put("parIntention", lignes);
        r.put("entreesSuspectes", journal.countBySuspectTrueAndHorodatageAfter(depuis));
        r.put("sessionsActives", sessions.taille());
        r.put("memoireUtiliseeMo", (jvm.totalMemory() - jvm.freeMemory()) / (1024 * 1024));
        r.put("memoireMaxMo", jvm.maxMemory() / (1024 * 1024));
        return r;
    }

    private void limiter(Contexte u) {
        if (!limiteur.autoriser(u.cle())) {
            tracer(u, null, "LIMITE", null, System.nanoTime(), "", false);
            throw new TropDeRequetes();
        }
    }

    private Contexte direction() {
        Contexte u = contexte();
        if (!u.admin()) throw new AccessDeniedException("Réservé à la direction de la structure.");
        return u;
    }

    /** Identité vérifiée : le compte authentifié par le jeton, sa structure et ses droits effectifs (modules actifs compris). */
    Contexte contexte() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Utilisateur user) || user.getTenantId() == null || user.getTenantId() <= 0)
            throw new AccessDeniedException("Assistant réservé au personnel d'une structure.");
        String role = user.getRoleType() == null ? null : user.getRoleType().getNom();
        if (role == null || "PATIENT".equals(role)) throw new AccessDeniedException("Assistant réservé au personnel d'une structure.");
        Structure s = structures.current();
        Set<ModuleStructure> modules = s.moduleActif(null) ? EnumSet.copyOf(s.getModules()) : EnumSet.noneOf(ModuleStructure.class);
        return new Contexte(user.getId(), role, user.getTenantId(), Set.copyOf(structures.permissions(user)), modules);
    }

    private void tracer(Contexte u, Intention intention, String statut, Double confiance, long debut, String entites, boolean suspect) {
        tracer(u, intention, statut, confiance, debut, entites, null, suspect);
    }

    private static String objetsJournal(Issue issue) {
        if (!Set.of("EXECUTE", "EXECUTE_SUITE_EN_ATTENTE", "EXECUTION_PARTIELLE").contains(issue.statut())) return null;
        Map<?, ?> resultat = issue.reponse().resultat();
        if (resultat == null) return null;
        if (resultat.get("actionEffectuee") instanceof Map<?, ?> precedent) resultat = precedent;
        StringJoiner objets = new StringJoiner(",");
        for (String cle : IDENTIFIANTS_JOURNAL) {
            if (resultat.get(cle) instanceof Number id && id.longValue() > 0) objets.add(cle + "=" + id.longValue());
        }
        return objets.length() == 0 ? null : objets.toString();
    }

    private void tracer(Contexte u, Intention intention, String statut, Double confiance, long debut, String entites,
                        String objets, boolean suspect) {
        long ms = (System.nanoTime() - debut) / 1_000_000;
        String nomIntention = intention == null ? "-" : intention.name();
        if (ms > DUREE_ALERTE_MS) LOG.warn("assistant lent structure={} utilisateur={} intention={} statut={} duree={}ms",
            u.structureId(), u.utilisateurId(), nomIntention, statut, ms);
        else LOG.info("assistant structure={} utilisateur={} intention={} statut={} confiance={} duree={}ms entites=[{}]{}",
            u.structureId(), u.utilisateurId(), nomIntention, statut, confiance, ms, entites, suspect ? " entree-suspecte" : "");
        try {
            journal.save(new JournalAssistant(u.utilisateurId(), u.role(), nomIntention, statut, confiance, ms,
                entites.length() > 120 ? entites.substring(0, 120) : entites,
                objets == null || objets.length() <= 140 ? objets : objets.substring(0, 140), suspect));
        } catch (RuntimeException e) {
            LOG.warn("journal de l'assistant indisponible : {}", e.getClass().getSimpleName());
        }
    }
}
