package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.TarifModule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TarifModuleRepository extends JpaRepository<TarifModule, ModuleStructure> {}
