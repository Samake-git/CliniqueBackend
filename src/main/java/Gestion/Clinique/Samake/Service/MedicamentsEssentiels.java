package Gestion.Clinique.Samake.Service;

import java.util.List;

/**
 * Liste de base de médicaments essentiels courants, en DCI avec dosage, forme et voie, pour suggérer la saisie
 * quand la pharmacie de la structure ne les a pas encore en stock. Ce n’est pas la liste nationale complète.
 */
final class MedicamentsEssentiels {
    private MedicamentsEssentiels() {}

    private static OrdonnanceService.Medicament m(String nom, String forme, String voie) {
        return new OrdonnanceService.Medicament(nom, forme, voie, "LISTE", null, null);
    }

    static final List<OrdonnanceService.Medicament> LISTE = List.of(
            m("Paracétamol 500 mg", "Comprimé", "Orale"),
            m("Paracétamol 1 g", "Comprimé", "Orale"),
            m("Paracétamol 120 mg/5 ml", "Sirop", "Orale"),
            m("Paracétamol 1 g/100 ml", "Perfusion", "Intraveineuse"),
            m("Ibuprofène 400 mg", "Comprimé", "Orale"),
            m("Ibuprofène 100 mg/5 ml", "Suspension buvable", "Orale"),
            m("Diclofénac 50 mg", "Comprimé", "Orale"),
            m("Diclofénac 75 mg/3 ml", "Injectable", "Intramusculaire"),
            m("Acide acétylsalicylique 500 mg", "Comprimé", "Orale"),
            m("Tramadol 50 mg", "Gélule", "Orale"),
            m("Amoxicilline 500 mg", "Gélule", "Orale"),
            m("Amoxicilline 250 mg/5 ml", "Suspension buvable", "Orale"),
            m("Amoxicilline + acide clavulanique 1 g/125 mg", "Comprimé", "Orale"),
            m("Amoxicilline + acide clavulanique 100 mg/12,5 mg/ml", "Suspension buvable", "Orale"),
            m("Cotrimoxazole 400 mg/80 mg", "Comprimé", "Orale"),
            m("Cotrimoxazole 200 mg/40 mg/5 ml", "Suspension buvable", "Orale"),
            m("Ciprofloxacine 500 mg", "Comprimé", "Orale"),
            m("Métronidazole 250 mg", "Comprimé", "Orale"),
            m("Métronidazole 500 mg", "Comprimé", "Orale"),
            m("Métronidazole 125 mg/5 ml", "Suspension buvable", "Orale"),
            m("Doxycycline 100 mg", "Comprimé", "Orale"),
            m("Azithromycine 500 mg", "Comprimé", "Orale"),
            m("Érythromycine 500 mg", "Comprimé", "Orale"),
            m("Ceftriaxone 1 g", "Injectable", "Intraveineuse"),
            m("Cefixime 200 mg", "Comprimé", "Orale"),
            m("Gentamicine 80 mg/2 ml", "Injectable", "Intramusculaire"),
            m("Benzathine benzylpénicilline 2,4 MUI", "Injectable", "Intramusculaire"),
            m("Artéméther + luméfantrine 20 mg/120 mg", "Comprimé", "Orale"),
            m("Artésunate + amodiaquine 100 mg/270 mg", "Comprimé", "Orale"),
            m("Artésunate 60 mg", "Injectable", "Intraveineuse"),
            m("Quinine 300 mg", "Comprimé", "Orale"),
            m("Sulfadoxine + pyriméthamine 500 mg/25 mg", "Comprimé", "Orale"),
            m("Albendazole 400 mg", "Comprimé", "Orale"),
            m("Mébendazole 100 mg", "Comprimé", "Orale"),
            m("Praziquantel 600 mg", "Comprimé", "Orale"),
            m("Fluconazole 150 mg", "Gélule", "Orale"),
            m("Miconazole 2 %", "Crème", "Cutanée"),
            m("Nystatine 100 000 UI", "Comprimé vaginal", "Vaginale"),
            m("Tétracycline 1 %", "Pommade ophtalmique", "Ophtalmique"),
            m("Sels de réhydratation orale (SRO)", "Sachet", "Orale"),
            m("Zinc 20 mg", "Comprimé dispersible", "Orale"),
            m("Sulfate ferreux + acide folique 200 mg/0,4 mg", "Comprimé", "Orale"),
            m("Acide folique 5 mg", "Comprimé", "Orale"),
            m("Vitamine A 200 000 UI", "Capsule", "Orale"),
            m("Oméprazole 20 mg", "Gélule", "Orale"),
            m("Métoclopramide 10 mg", "Comprimé", "Orale"),
            m("Butylscopolamine 20 mg/ml", "Injectable", "Intramusculaire"),
            m("Amlodipine 5 mg", "Comprimé", "Orale"),
            m("Nifédipine 20 mg LP", "Comprimé", "Orale"),
            m("Hydrochlorothiazide 25 mg", "Comprimé", "Orale"),
            m("Énalapril 10 mg", "Comprimé", "Orale"),
            m("Captopril 25 mg", "Comprimé", "Orale"),
            m("Furosémide 40 mg", "Comprimé", "Orale"),
            m("Méthyldopa 250 mg", "Comprimé", "Orale"),
            m("Metformine 500 mg", "Comprimé", "Orale"),
            m("Glibenclamide 5 mg", "Comprimé", "Orale"),
            m("Salbutamol 100 µg/dose", "Aérosol doseur", "Inhalée"),
            m("Prednisolone 5 mg", "Comprimé", "Orale"),
            m("Dexaméthasone 4 mg/ml", "Injectable", "Intramusculaire"),
            m("Chlorphénamine 4 mg", "Comprimé", "Orale"),
            m("Loratadine 10 mg", "Comprimé", "Orale"),
            m("Diazépam 10 mg/2 ml", "Injectable", "Intramusculaire"),
            m("Ocytocine 10 UI/ml", "Injectable", "Intramusculaire"),
            m("Misoprostol 200 µg", "Comprimé", "Orale"),
            m("Sulfate de magnésium 50 %", "Injectable", "Intraveineuse"),
            m("Ringer lactate 500 ml", "Perfusion", "Intraveineuse"),
            m("Chlorure de sodium 0,9 % 500 ml", "Perfusion", "Intraveineuse"),
            m("Glucose 5 % 500 ml", "Perfusion", "Intraveineuse"));

    /** L’entrée de la liste dont le nom commence comme le produit donné (« Paracétamol 500 » → Paracétamol 500 mg). */
    static OrdonnanceService.Medicament chercher(String produit) {
        String cle = OrdonnanceService.normaliser(produit);
        if (cle.isBlank()) return null;
        for (OrdonnanceService.Medicament medicament : LISTE) {
            String nom = OrdonnanceService.normaliser(medicament.nom());
            if (nom.equals(cle) || nom.startsWith(cle + " ") || nom.startsWith(cle)) return medicament;
        }
        String dci = OrdonnanceService.dci(produit);
        return LISTE.stream().filter(m -> OrdonnanceService.dci(m.nom()).equals(dci)).findFirst().orElse(null);
    }
}
