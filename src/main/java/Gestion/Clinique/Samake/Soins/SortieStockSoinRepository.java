package Gestion.Clinique.Samake.Soins;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SortieStockSoinRepository extends JpaRepository<SortieStockSoin, Long> {
    List<SortieStockSoin> findByAdministration_Id(Long administration);
}
