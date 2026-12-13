package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.ModuleStructure;

/**
 * Actes qu'un service enregistre et que la caisse encaisse ensuite. Le tarif de chaque acte se règle dans la caisse
 * (0 FCFA = acte gratuit : rien n'est dû, par exemple pour la gratuité de la césarienne ou des CPN).
 */
public enum ActeTarife {
    CPN(ModuleStructure.MATERNITE, "Consultation prénatale (CPN)"),
    ACCOUCHEMENT(ModuleStructure.MATERNITE, "Accouchement par voie basse"),
    ACCOUCHEMENT_INSTRUMENTAL(ModuleStructure.MATERNITE, "Accouchement instrumental (ventouse, forceps)"),
    CESARIENNE(ModuleStructure.MATERNITE, "Césarienne"),
    CPON(ModuleStructure.MATERNITE, "Consultation postnatale (CPoN)"),
    PF(ModuleStructure.MATERNITE, "Consultation de planification familiale");

    private final ModuleStructure module;
    private final String libelle;

    ActeTarife(ModuleStructure module, String libelle) {
        this.module = module;
        this.libelle = libelle;
    }

    public ModuleStructure module() { return module; }
    public String libelle() { return libelle; }
}
