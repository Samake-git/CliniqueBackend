package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Model.ModuleStructure;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/**
 * Faits vérifiés lus dans la base de la structure courante (jamais saisis par l'utilisateur dans la conversation).
 * Un champ {@code null} signifie « donnée indisponible » : la règle correspondante est alors non évaluée.
 */
public record DonneesAudit(
    String typeStructure,
    boolean nomRenseigne, boolean adresseRenseignee, boolean telephoneRenseigne, boolean agrementRenseigne,
    boolean logoPresent, boolean cachetPresent,
    Set<ModuleStructure> modules, boolean abonnementActif, LocalDate abonnementJusquau,
    long comptesPersonnelActifs, Map<String, Long> comptesParRole,
    long medecins, long medecinsSansNumeroOrdre,
    long tarifsConsultation, long tarifsGratuits,
    long patients, long patientsSansDossier,
    Long seuilValidationDepenses, long categoriesAvecBudget,
    long depensesPayees90j, long depensesPayeesSansPiece90j, long depensesEnAttentePlusDe7j) {

    public boolean module(ModuleStructure m) { return modules.contains(m); }

    public long role(String role) { return comptesParRole.getOrDefault(role, 0L); }
}
