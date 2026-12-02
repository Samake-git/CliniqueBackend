package Gestion.Clinique.Samake.Abonnement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeclarationPaiementRepository extends JpaRepository<DeclarationPaiement, Long> {
    List<DeclarationPaiement> findByStructureIdOrderByIdDesc(Long structureId);
    List<DeclarationPaiement> findTop200ByStatutOrderByIdAsc(DeclarationPaiement.Statut statut);
    List<DeclarationPaiement> findTop200ByOrderByIdDesc();
    boolean existsByFactureIdAndStatut(Long factureId, DeclarationPaiement.Statut statut);
}
