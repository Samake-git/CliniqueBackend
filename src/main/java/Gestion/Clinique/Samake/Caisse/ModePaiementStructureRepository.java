package Gestion.Clinique.Samake.Caisse;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ModePaiementStructureRepository extends JpaRepository<ModePaiementStructure, Long> {
    List<ModePaiementStructure> findAllByOrderByOrdreAscIdAsc();
    List<ModePaiementStructure> findByActifTrueOrderByOrdreAscIdAsc();
    long countByActifTrue();
}
