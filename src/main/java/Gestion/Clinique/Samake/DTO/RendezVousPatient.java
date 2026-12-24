package Gestion.Clinique.Samake.DTO;

import Gestion.Clinique.Samake.Model.EmploiDuTemps;
import Gestion.Clinique.Samake.Model.RendezVous;
import Gestion.Clinique.Samake.Model.StatutRendezVous;
import Gestion.Clinique.Samake.Model.Utilisateur;

import java.time.format.DateTimeFormatter;

/** Ce que le patient voit de son rendez-vous dans l'application mobile : rien du compte du médecin en dehors de son nom et de sa spécialité. */
public record RendezVousPatient(int id, String description, String jour, String heureDebut, String heureFin, String statut,
                                Creneau emploiDuTemps, Medecin medecin, String motifAnnulation) {
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy"), HEURE = DateTimeFormatter.ofPattern("HH:mm:ss");

    public record Medecin(Long id, String nom, String prenom, String specialite) {
        static Medecin de(Utilisateur u) {
            return u == null ? null : new Medecin(u.getId(), u.getNom() == null ? "" : u.getNom(), u.getPrenom() == null ? "" : u.getPrenom(), u.getSpecialite());
        }
    }

    /** {@code status} : « Disponible » ou « Complet ». */
    public record Creneau(Long id, String jour, String heureDebut, String heureFin, String status, boolean validDisponibility, Medecin createur) {
        public static Creneau de(EmploiDuTemps e, boolean complet) {
            return e == null ? null : new Creneau(e.getId(), JOUR.format(e.getJour()), HEURE.format(e.getHeureDebut()), HEURE.format(e.getHeureFin()),
                    complet ? "Complet" : "Disponible", true, Medecin.de(e.getCreateur()));
        }
    }

    public static RendezVousPatient de(RendezVous r) {
        return new RendezVousPatient(r.getId(), r.getDescription(), JOUR.format(r.getJour()), HEURE.format(r.getHeureDebut()), HEURE.format(r.getHeureFin()),
                StatutRendezVous.lire(r.getStatut()), Creneau.de(r.getEmploiDuTemps(), false), Medecin.de(r.getMedecin()), r.getMotifAnnulation());
    }
}
