package Gestion.Clinique.Samake.Abonnement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeclarationPaiementRepository extends JpaRepository<DeclarationPaiement, Long> {
    /** Les 50 dernières déclarations d'une structure : largement assez pour l'état de ses factures ouvertes. */
    List<DeclarationPaiement> findTop50ByStructureIdOrderByIdDesc(Long structureId);
    List<DeclarationPaiement> findTop200ByStatutOrderByIdAsc(DeclarationPaiement.Statut statut);
    List<DeclarationPaiement> findTop200ByOrderByIdDesc();
    boolean existsByFactureIdAndStatut(Long factureId, DeclarationPaiement.Statut statut);
}
