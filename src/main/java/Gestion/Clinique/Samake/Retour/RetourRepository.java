package Gestion.Clinique.Samake.Retour;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

interface RetourRepository extends JpaRepository<RetourStructure, Long> {
    List<RetourStructure> findTop100ByStructureIdOrderByIdDesc(Long structureId);
    List<RetourStructure> findTop100ByStructureIdAndAuteurIdOrderByIdDesc(Long structureId, Long auteurId);
    List<RetourStructure> findTop300ByOrderByIdDesc();
    List<RetourStructure> findTop300ByStatutOrderByIdDesc(RetourStructure.Statut statut);
    long countByStatut(RetourStructure.Statut statut);
    long countByAuteurIdAndStructureIdAndCreeLeAfter(Long auteurId, Long structureId, Instant depuis);
}
