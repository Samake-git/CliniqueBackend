package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.ModuleStructure;

/** D'où vient ce que le patient doit : chaque service crée sa dette, la caisse les encaisse toutes. */
public enum SourceDu {
    VISITE(ModuleStructure.ACCUEIL, "Consultation et analyses"),
    PHARMACIE(ModuleStructure.PHARMACIE, "Pharmacie"),
    SEJOUR(ModuleStructure.HOSPITALISATION, "Hospitalisation"),
    REEDUCATION(ModuleStructure.REEDUCATION, "Kinésithérapie"),
    PRESTATION(null, "Prestation de service");

    private final ModuleStructure module;
    private final String service;

    SourceDu(ModuleStructure module, String service) {
        this.module = module;
        this.service = service;
    }

    public ModuleStructure module() { return module; }
    public String service() { return service; }
}
