package Gestion.Clinique.Samake.Personnel;

import Gestion.Clinique.Samake.Model.EtatTicket;
import Gestion.Clinique.Samake.Model.StatutRendezVous;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.RendezVousRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Les médecins qu'on peut choisir (ticket, rendez-vous, hospitalisation) : de quoi savoir qui est qui, sans leurs données privées. */
@Service
@Transactional(readOnly = true)
public class MedecinsService {
    public static final ZoneId ZONE = ZoneId.of("Africa/Bamako");
    private final UtilisateurRepository utilisateurs;
    private final TicketRepository tickets;
    private final RendezVousRepository rendezVous;

    public MedecinsService(UtilisateurRepository utilisateurs, TicketRepository tickets, RendezVousRepository rendezVous) {
        this.utilisateurs = utilisateurs;
        this.tickets = tickets;
        this.rendezVous = rendezVous;
    }

    /**
     * @param enCharge     patients pris en charge ou en consultation aujourd'hui
     * @param enAttente    tickets du jour qui attendent ce médecin
     * @param rendezVous   rendez-vous du jour (hors annulés)
     */
    public record Medecin(Long id, String nom, String prenom, String role, String specialite, String service,
                          long enCharge, long enAttente, long rendezVous, boolean moi) {}

    public List<Medecin> liste(boolean sagesFemmes, Long moi) {
        LocalDate jour = LocalDate.now(ZONE);
        Date debut = Date.from(jour.atStartOfDay(ZONE).toInstant());
        Map<Long, Long> charge = nombres(tickets.enChargeParMedecin(List.of(EtatTicket.PRIS_EN_CHARGE, EtatTicket.EN_CONSULTATION), debut));
        Map<Long, Long> attente = nombres(tickets.enAttenteParMedecin(EtatTicket.EN_ATTENTE, debut));
        Map<Long, Long> rdv = nombres(rendezVous.compterParMedecin(jour, StatutRendezVous.NON_ATTENDUS));
        return utilisateurs.personnelAvecDroits().stream().filter(u -> consulte(u) || sagesFemmes && "SAGE_FEMME".equals(role(u)) && u.isEnabled())
                .sorted(Comparator.comparing((Utilisateur u) -> vide(u.getNom()), String.CASE_INSENSITIVE_ORDER).thenComparing(u -> vide(u.getPrenom())))
                .map(u -> new Medecin(u.getId(), u.getNom(), u.getPrenom(), role(u), blanc(u.getSpecialite()),
                        u.getDepartement() == null ? null : u.getDepartement().getNom(), charge.getOrDefault(u.getId(), 0L),
                        attente.getOrDefault(u.getId(), 0L), rdv.getOrDefault(u.getId(), 0L), u.getId().equals(moi))).toList();
    }

    /** Qui reçoit des patients : les médecins, et le personnel à qui la direction a donné le droit de consulter (le directeur s'il a une spécialité). */
    public static boolean consulte(Utilisateur u) {
        if (!u.isEnabled()) return false;
        String role = role(u);
        if ("ADMIN".equals(role)) return blanc(u.getSpecialite()) != null;
        return "MEDECIN".equals(role) || u.permissionsEffectives().contains(Permission.CONSULTATIONS_CREATE.code());
    }

    /** Médecin choisi dans une liste ; nul si aucun choix. */
    public Utilisateur choisi(Long id, boolean sagesFemmes) {
        if (id == null) return null;
        return utilisateurs.findById(id).filter(u -> consulte(u) || sagesFemmes && u.isEnabled() && "SAGE_FEMME".equals(role(u)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ce médecin n’est plus disponible : choisissez-en un autre."));
    }

    /** « Dr Awa Diarra » ; « Mme/M. » n'est pas deviné : une sage-femme est nommée sans titre. */
    public static String nom(Utilisateur u) {
        if (u == null) return null;
        String nom = (vide(u.getPrenom()) + " " + vide(u.getNom())).strip();
        if (nom.isEmpty()) return "Médecin";
        return "SAGE_FEMME".equals(role(u)) ? nom : "Dr " + nom;
    }

    public static String role(Utilisateur u) { return u.getRoleType() == null ? "" : u.getRoleType().getNom(); }

    private static Map<Long, Long> nombres(List<Object[]> lignes) {
        Map<Long, Long> m = new HashMap<>();
        for (Object[] l : lignes) m.put((Long) l[0], ((Number) l[1]).longValue());
        return m;
    }

    private static String vide(String s) { return s == null ? "" : s.strip(); }
    private static String blanc(String s) { return s == null || s.isBlank() ? null : s.strip(); }
}
