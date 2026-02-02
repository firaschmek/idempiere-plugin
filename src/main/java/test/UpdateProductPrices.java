package test;

import java.math.BigDecimal;
import org.compiere.model.MOrder;
import org.compiere.model.MOrderLine;
import org.compiere.model.MProduct;
import org.compiere.model.MProductPrice;
import org.compiere.process.ProcessInfoParameter;
import org.compiere.process.SvrProcess;
import org.compiere.util.DB;

public class UpdateProductPrices extends SvrProcess {

    private int p_C_Order_ID = 0;

    @Override
    protected void prepare() {
        ProcessInfoParameter[] params = getParameter();
        for (ProcessInfoParameter param : params) {
            String name = param.getParameterName();
            if ("C_Order_ID".equals(name)) {
                p_C_Order_ID = param.getParameterAsInt();
            }
        }

        if (p_C_Order_ID == 0) {
            p_C_Order_ID = getRecord_ID();
        }
    }

    @Override
    protected String doIt() throws Exception {

        if (p_C_Order_ID == 0) {
            throw new Exception("Aucune commande sélectionnée");
        }

        MOrder order = new MOrder(getCtx(), p_C_Order_ID, get_TrxName());

        if (order.get_ID() == 0) {
            throw new Exception("Commande introuvable");
        }

        if (order.isSOTrx()) {
            throw new Exception("Cette commande n'est pas une commande d'achat");
        }

        addLog("========================================");
        addLog("MISE À JOUR PRIX - COMMANDE: " + order.getDocumentNo());
        addLog("========================================");

        MOrderLine[] lines = order.getLines();
        int nbProduitsMaj = 0;

        for (MOrderLine line : lines) {

            // Récupérer les prix calculés
            Object prixRevientObj = line.get_Value("Custom_PrixRevient");
            Object prixVenteObj = line.get_Value("Custom_PrixVente");

            if (prixRevientObj == null || prixVenteObj == null) {
                addLog("ATTENTION: Ligne sans prix calculé pour " + line.getProduct().getName());
                continue;
            }

            BigDecimal prixRevient = (BigDecimal) prixRevientObj;
            BigDecimal prixVente = (BigDecimal) prixVenteObj;

            if (prixRevient.compareTo(BigDecimal.ZERO) == 0) {
                addLog("ATTENTION: Prix revient = 0 pour " + line.getProduct().getName());
                addLog("  → Ligne ignorée, lancez d'abord 'Calcul Prix'");
                continue;
            }

            MProduct product = line.getProduct();

            // === 1. MISE À JOUR PRIX DE REVIENT ===
            Object ancienPrixRevientObj = product.get_Value("PriceStd");
            BigDecimal ancienPrixRevient = ancienPrixRevientObj != null ?
                    (BigDecimal) ancienPrixRevientObj : BigDecimal.ZERO;

            product.set_ValueOfColumn("PriceStd", prixRevient);
            product.saveEx();

            addLog("Produit: " + product.getName());
            addLog("  Ancien Prix Revient: " + ancienPrixRevient);
            addLog("  Nouveau Prix Revient: " + prixRevient);

            // === 2. MISE À JOUR PRIX DE VENTE (VERSION SIMPLE) ===

            // Chercher la version de prix standard
            String sql = "SELECT plv.M_PriceList_Version_ID " +
                    "FROM M_PriceList_Version plv " +
                    "JOIN M_PriceList pl ON plv.M_PriceList_ID = pl.M_PriceList_ID " +
                    "WHERE pl.IsSOPriceList='Y' AND pl.AD_Client_ID=? " +
                    "AND plv.IsActive='Y' " +
                    "ORDER BY plv.ValidFrom DESC";

            int M_PriceList_Version_ID = DB.getSQLValue(get_TrxName(), sql, getAD_Client_ID());

            if (M_PriceList_Version_ID <= 0) {
                addLog("  ATTENTION: Aucune liste de prix trouvée");
                continue;
            }

            MProductPrice productPrice = MProductPrice.get(getCtx(),
                    M_PriceList_Version_ID,
                    product.get_ID(),
                    get_TrxName());

            if (productPrice == null) {
                // Créer si n'existe pas
                productPrice = new MProductPrice(getCtx(),
                        M_PriceList_Version_ID,
                        product.get_ID(),
                        get_TrxName());
                productPrice.setPriceList(prixVente);
                productPrice.setPriceStd(prixVente);
                productPrice.setPriceLimit(prixVente);
                productPrice.saveEx();

                addLog("  Prix Vente CRÉÉ: " + prixVente);
            } else {
                // VERSION SIMPLE : Toujours prendre le nouveau prix
                BigDecimal ancienPrixVente = productPrice.getPriceList();

                productPrice.setPriceList(prixVente);
                productPrice.setPriceStd(prixVente);
                productPrice.saveEx();

                addLog("  Ancien Prix Vente: " + ancienPrixVente);
                addLog("  Nouveau Prix Vente: " + prixVente);
            }

            addLog("---");
            nbProduitsMaj++;
        }

        return "✓ Mise à jour terminée - " + nbProduitsMaj + " produits mis à jour";
    }
}