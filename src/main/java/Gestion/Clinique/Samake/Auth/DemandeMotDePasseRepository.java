package Gestion.Clinique.Samake.Auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DemandeMotDePasseRepository extends JpaRepository<DemandeMotDePasse, Long> {
    Optional<DemandeMotDePasse> findFirstByUtilisateurIdAndStatut(Long utilisateurId, DemandeMotDePasse.Statut statut);
    List<DemandeMotDePasse> findByUtilisateurIdAndStatut(Long utilisateurId, DemandeMotDePasse.Statut statut);
    List<DemandeMotDePasse> findTop100ByStatutOrderByDemandeLeDesc(DemandeMotDePasse.Statut statut);
    Optional<DemandeMotDePasse> findByJetonEmpreinte(String empreinte);
    long countByStatut(DemandeMotDePasse.Statut statut);
}
