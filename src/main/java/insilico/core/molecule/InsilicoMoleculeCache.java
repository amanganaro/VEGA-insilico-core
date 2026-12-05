package insilico.core.molecule;


import com.fasterxml.jackson.annotation.JsonAutoDetect;
import insilico.core.alerts.Alert;
import insilico.core.alerts.AlertList;
import insilico.core.descriptor.Descriptor;
import insilico.core.descriptor.DescriptorBlock;
import insilico.core.descriptor.blocks.AtomCenteredFragments;
import insilico.core.descriptor.blocks.Constitutional;
import insilico.core.descriptor.blocks.Rings;
import insilico.core.descriptor.blocks.weights.basic.WeightsMass;
import insilico.core.descriptor.blocks.weights.iBasicWeight;
import insilico.core.exception.GenericFailureException;
import insilico.core.exception.InvalidMoleculeException;
import insilico.core.exception.MoleculeConversionException;
import insilico.core.localization.StringSelectorCore;
import insilico.core.molecule.acf.ACFItemList;
import insilico.core.molecule.conversion.SmilesMolecule;
import insilico.core.molecule.matrix.*;
import insilico.core.molecule.tools.Manipulator;
import insilico.core.similarity.SimilarityDescriptors;
import insilico.core.similarity.SimilarityDescriptorsBuilder;
import lombok.extern.slf4j.Slf4j;
import org.openscience.cdk.RingSet;
import org.openscience.cdk.exception.CDKException;
import org.openscience.cdk.graph.Cycles;
import org.openscience.cdk.interfaces.IAtomContainer;
import org.openscience.cdk.ringsearch.AllRingsFinder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.util.ArrayList;

/**
 * Class to wrap InsilicoMolecule structures' cached data
 */
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY, getterVisibility = JsonAutoDetect.Visibility.NONE, setterVisibility = JsonAutoDetect.Visibility.NONE)

@Slf4j
public class InsilicoMoleculeCache implements Serializable, Cloneable {


    private static final long serialVersionUID = 1L;

    private IAtomContainer structure;
    private IAtomContainer structureExplicitH;
    private RingSet SSSR;
    private RingSet allRings;
    private ArrayList<MoleculeMatrix> matrices;
    private AlertList structuralAlerts;
    private SimilarityDescriptors similarityDescriptors;
    private ACFItemList ACF;
    private Double MW;
    private ArrayList<Descriptor> basicDescriptors;


    /**
     * Reset class for object's properties. Delete structure's data
     */
    public final void ClearCache() {
        ClearCachePreserveStructure();
        structure = null;
        structureExplicitH = null;
    }

    /**
     * Reset class for object's properties. Doesn't delete structure's data
     */
    public final void ClearCachePreserveStructure() {
        SSSR = null;
        allRings = null;
        matrices = new ArrayList<>();
        structuralAlerts = new AlertList();
        similarityDescriptors = null;
        ACF = null;
        MW = null;
        basicDescriptors = null;
    }

    public InsilicoMoleculeCache() {
        ClearCachePreserveStructure();
        ClearCache();
    }


    public void SetStructure(IAtomContainer newStructure){
        this.structure = newStructure;
    }

    /**
     * Calculates the MW (correct value, not scaled) for the molecule. Uses the stored value, or calculate and store it
     * here if found null.
     *
     * @param SMILES
     * @return
     * @throws InvalidMoleculeException
     */
    public double GetMolecularWeight(String SMILES) throws InvalidMoleculeException {

        if (MW != null)
            return MW;

        IAtomContainer m = this.GetStructure(SMILES, false);

        int nSK = m.getAtomCount();
        iBasicWeight ws = new WeightsMass();
        double[] weights = ws.getWeights(m);

        double sum = 0;
        for (int i=0; i<nSK; i++) {
            if (weights[i] == Descriptor.MISSING_VALUE) {
                log.warn(StringSelectorCore.getString("ismolecule_cache_missing_value_for_mw"));
                throw new InvalidMoleculeException(StringSelectorCore.getString("ismolecule_cache_missing_value_for_mw"));
            }
            sum += weights[i];
        }

        // The H-depleted structure is used, so the H are implicit counts on the atoms. The only H still present as
        // atoms are the ones kept by removeHydrogens (isotopes, charged H, H2, bridging H): their weight is already in
        // the sum above and their own implicit count is zero, so nothing is counted twice.
        int nH = 0;
        for (int i=0; i<nSK; i++)
            nH += Manipulator.CountImplicitHydrogens(m.getAtom(i));
        sum += nH * ws.getWeight("H");

        this.MW = sum;
        return MW;
    }

    /**
     * Get the IAtomContainer for the current molecule. The stored structure is provided, or calculated and stored here
     * if found null. H-depleted and H-filled structures are stored separately, the flag explicitHydrogen tells which
     * should be used.
     *
     * @param SMILES
     * @param explicitHydrogen
     * @return
     * @throws InvalidMoleculeException
     */
    public IAtomContainer GetStructure(String SMILES, boolean explicitHydrogen) throws InvalidMoleculeException {

        if (!explicitHydrogen) {

            if (structure != null) {
                return structure;
            }

            try {
                structure = SmilesMolecule.CreateCDKMolecule(SMILES, new InsilicoMoleculeMessages());
            } catch (MoleculeConversionException ex) {
                String err = String.format(StringSelectorCore.getString("ismolecule_failed_normalization"), SMILES);
                log.warn(err);
                throw new InvalidMoleculeException(err);
            }

            return structure;

        } else {

            if (structureExplicitH != null) {
                return structureExplicitH;
            }

            try {
                structureExplicitH = Manipulator.AddHydrogens(GetStructure(SMILES, false));
            } catch (GenericFailureException ex) {
                String err = String.format(StringSelectorCore.getString("ismolecule_failed_normalization"), SMILES);
                log.warn(err);
                throw new InvalidMoleculeException(err);
            }

            return structureExplicitH;
        }
    }


    public ArrayList<Descriptor> getBasicDescriptors(InsilicoMolecule mol) throws InvalidMoleculeException {
        if (basicDescriptors == null) {

            // Basic descriptors blocks
            ArrayList<DescriptorBlock> blocks = new ArrayList<>();
            blocks.add(new Constitutional());
            blocks.add(new Rings());
            blocks.add(new AtomCenteredFragments());

            for (DescriptorBlock b : blocks)
                b.Calculate(mol);

            basicDescriptors = new ArrayList<>();
            for (DescriptorBlock b : blocks)
                for (Descriptor d : b.GetAllDescriptors())
                    basicDescriptors.add(d);
        }
        return basicDescriptors;
    }


    /**
     * GET SSR
     * @param SMILES
     * @param explicitHydrogen
     * @return
     * @throws InvalidMoleculeException
     */
    public RingSet GetSSSR (String SMILES, boolean explicitHydrogen) throws InvalidMoleculeException {
        if (SSSR == null){
            Cycles cycles = Cycles.sssr(GetStructure(SMILES, explicitHydrogen));
            SSSR = (RingSet) cycles.toRingSet();
//            DEPRECATED
//            SSSRFinder rf = new SSSRFinder(GetStructure());
//            SSSR = (RingSet) rf.findSSSR();
        }
        return SSSR;
    }

    /**
     * Find all rings for given InsilicoMolecule object
     * @param SMILES InsilicoMolecule smiles
     * @param explicitHydrogen InsilicoMolecule flag for explicyt hydrogen
     * @param warnings InsilicoMolecule's warning messages
     * @param errors InsilicoMolecule's error messages
     * @return
     * @throws InvalidMoleculeException
     */
    public RingSet GetAllRings(String SMILES, boolean explicitHydrogen, InsilicoMoleculeMessages warnings, InsilicoMoleculeMessages errors) throws InvalidMoleculeException{
        if (allRings == null){
            AllRingsFinder ringsFinder = new AllRingsFinder();
            try {
                allRings = (RingSet) ringsFinder.findAllRings(GetStructure(SMILES, explicitHydrogen));
            } catch (CDKException ex) {

                errors.AddMessage(StringSelectorCore.getString("ismolecule_rings_error_molmessages"));

                log.warn(String.format(StringSelectorCore.getString("ismolecule_rings_molecule_error"), SMILES));
                throw new InvalidMoleculeException(String.format(StringSelectorCore.getString("ismolecule_rings_molecule_error"), SMILES));
            }
        }
        return allRings;
    }

    public boolean HasSimilarityDescriptors() {
        return !(similarityDescriptors == null);
    }

    public SimilarityDescriptors GetSimilarityDescriptors(InsilicoMolecule Mol) {
        if (similarityDescriptors == null) {
            SimilarityDescriptorsBuilder sb = new SimilarityDescriptorsBuilder();
            similarityDescriptors = sb.Calculate(Mol);
        }
        return similarityDescriptors;
    }

    public void SetSimilarityDescriptors(SimilarityDescriptors SimilarityDescriptors) {
        this.similarityDescriptors = SimilarityDescriptors;
    }

    public boolean HasACF(){return !(ACF == null);}
    public ACFItemList  GetACF(){return ACF;}
    public void SetACF(ACFItemList ACFItems){
        this.ACF = ACFItems;
    }

    public AlertList GetAlerts(){return structuralAlerts;}
    public void PurgeAlerts(){structuralAlerts = new AlertList();}

    public void AddAlert(Alert alert){structuralAlerts.add(alert);}

    public void AddAlert(AlertList alert) {
        for (Alert a: alert.getSAList())
            structuralAlerts.add(a);
    }

    /**
     * Calculate MoleculeMatrix object for given SMILES
     * @param MatrixClass
     * @param SMILES
     * @param explicitHydrogen
     * @return
     * @throws GenericFailureException
     */
    public MoleculeMatrix GetMatrix(Class MatrixClass, String SMILES, boolean explicitHydrogen) throws GenericFailureException {

        // Check if already cached
        for (MoleculeMatrix matrix: matrices)
            if (matrix.getMatrixClass() == MatrixClass) return matrix;

        MoleculeMatrix matrix = null;
        try {

            if (MatrixClass == AdjacencyMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass, AdjacencyMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == BondAugMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass, BondAugMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == BurdenMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass, BurdenMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == ConnectionAugMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass, ConnectionAugMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == DistanceDetourMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass,DistanceDetourMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == EdgeAdjacencyMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass,EdgeAdjacencyMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == TopoDistanceMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass, TopoDistanceMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == TopoDistanceMatrixHFilled.class)
                matrix = new MoleculeMatrix(MatrixClass, TopoDistanceMatrixHFilled.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == LaplaceMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass,LaplaceMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));
            if (MatrixClass == BaryszMatrix.class)
                matrix = new MoleculeMatrix(MatrixClass,BaryszMatrix.getMatrix(this.GetStructure(SMILES,explicitHydrogen)));

        } catch (InvalidMoleculeException ex){
            String msg = String.format(StringSelectorCore.getString("ismolecule_build_matrix_fail"), MatrixClass.getName(), SMILES);
            log.warn(msg);
            throw new GenericFailureException(msg);
        }

        if (matrix != null) {
            this.matrices.add(matrix);
            return matrix;
        } else {
            String msg = String.format(StringSelectorCore.getString("ismolecule_build_matrix_fail"), MatrixClass.getName(), SMILES);
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    @Override
    public Object clone() throws CloneNotSupportedException {
        return super.clone();
    }
}
