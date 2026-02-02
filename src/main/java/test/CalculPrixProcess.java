package test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.compiere.model.MOrder;
import org.compiere.model.MOrderLine;
import org.compiere.model.MProduct;
import org.compiere.process.ProcessInfoParameter;
import org.compiere.process.SvrProcess;

public class CalculPrixProcess extends SvrProcess {

    private int p_C_Order_ID = 0;

    @Override
    protected void prepare() {
        // Récupérer le paramètre C_Order_ID
        ProcessInfoParameter[] params = getParameter();
        for (ProcessInfoParameter param : params) {
            String name = param.getParameterName();
            if ("C_Order_ID".equals(name)) {
                p_C_Order_ID = param.getParameterAsInt();
            }
        }

        // Si pas de paramètre, prendre l'ID du record courant
        if (p_C_Order_ID == 0) {
            p_C_Order_ID = getRecord_ID();
        }
    }

    @Override
    protected String doIt() throws Exception {

        // Vérification
        if (p_C_Order_ID == 0) {
            throw new Exception("Aucune commande sélectionnée");
        }

        // Charger la commande
        MOrder order = new MOrder(getCtx(), p_C_Order_ID, get_TrxName());

        if (order.get_ID() == 0) {
            throw new Exception("Commande introuvable ID: " + p_C_Order_ID);
        }

        // Vérifier que c'est une commande d'achat (Purchase Order)
        if (order.isSOTrx()) {
            throw new Exception("Cette commande n'est pas une commande d'achat");
        }

        // === PARAMÈTRES DE CALCUL ===

        // Taux de change (à adapter selon votre besoin)
        BigDecimal tauxChange = new BigDecimal("3.30");

        // Total de la facture en devise (somme des lignes)
        BigDecimal totalFactureDevise = order.getGrandTotal();

        // Frais additionnels en DT (à récupérer depuis Landed Cost ou mettre manuellement)
        BigDecimal totalFrais = new BigDecimal("1500.00");

        // === CALCUL DU COEFFICIENT ===
        // Formule : (Facture_Devise × Taux + Frais_DT) / (Facture_Devise × Taux)

        BigDecimal factureEnDT = totalFactureDevise.multiply(tauxChange);
        BigDecimal coutTotal = factureEnDT.add(totalFrais);
        BigDecimal coefficient = BigDecimal.ONE;

        if (factureEnDT.compareTo(BigDecimal.ZERO) != 0) {
            coefficient = coutTotal.divide(factureEnDT, 6, RoundingMode.HALF_UP);
        }

        // Logs pour debug
        addLog("========================================");
        addLog("COMMANDE: " + order.getDocumentNo());
        addLog("Total Facture Devise: " + totalFactureDevise);
        addLog("Taux de change: " + tauxChange);
        addLog("Facture en DT: " + factureEnDT);
        addLog("Frais DT: " + totalFrais);
        addLog("Coefficient: " + coefficient);
        addLog("========================================");

        // === TRAITEMENT DES LIGNES ===

        MOrderLine[] lines = order.getLines();
        int nbLignesTraitees = 0;

        for (MOrderLine line : lines) {

            // Prix unitaire en devise
            BigDecimal prixDevise = line.getPriceActual();

            // CALCUL PRIX DE REVIENT
            // Formule : Prix_Devise × Coefficient × Taux
            BigDecimal prixRevient = prixDevise
                    .multiply(coefficient)
                    .multiply(tauxChange)
                    .setScale(2, RoundingMode.HALF_UP);

            // Récupérer la marge du produit
            MProduct product = new MProduct(getCtx(), line.getM_Product_ID(), get_TrxName());
            BigDecimal marge = new BigDecimal("1.30"); // Valeur par défaut 30%

            // Si le champ Custom_Marge existe dans le produit
            Object margeObj = product.get_Value("Custom_Marge");
            if (margeObj != null && margeObj instanceof BigDecimal) {
                marge = (BigDecimal) margeObj;
            }

            // CALCUL PRIX DE VENTE
            // Formule : Prix_Revient × Marge
            BigDecimal prixVente = prixRevient
                    .multiply(marge)
                    .setScale(2, RoundingMode.HALF_UP);

            // MISE À JOUR DES CHAMPS DANS LA LIGNE
            line.set_ValueOfColumn("Custom_PrixRevient", prixRevient);
            line.set_ValueOfColumn("Custom_PrixVente", prixVente);
            line.saveEx();

            // Log
            addLog("Article: " + product.getName());
            addLog("  Prix Devise: " + prixDevise);
            addLog("  Marge: " + marge);
            addLog("  → Prix Revient: " + prixRevient + " DT");
            addLog("  → Prix Vente: " + prixVente + " DT");
            addLog("---");

            nbLignesTraitees++;
        }

        return "✓ Calcul terminé avec succès - " + nbLignesTraitees + " lignes traitées";
    }
}