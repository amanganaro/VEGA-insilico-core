package insilico.core.molecule;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import insilico.core.alerts.Alert;
import insilico.core.alerts.AlertList;
import insilico.core.descriptor.Descriptor;
import insilico.core.exception.GenericFailureException;
import insilico.core.exception.InvalidMoleculeException;
import insilico.core.exception.MatrixNotSupportedException;
import insilico.core.localization.StringSelectorCore;
import insilico.core.molecule.acf.ACFItemList;
import insilico.core.molecule.matrix.*;
import insilico.core.similarity.SimilarityDescriptors;
import insilico.core.tools.utils.MoleculeUtilities;
import lombok.extern.slf4j.Slf4j;
import org.openscience.cdk.RingSet;
import org.openscience.cdk.interfaces.IAtomContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.beans.Visibility;
import java.io.Serializable;
import java.util.ArrayList;

/**
 * Basic molecule object
 * It stores basic information for the molecule structure and all its related messages
 */
@Slf4j
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY, getterVisibility = JsonAutoDetect.Visibility.NONE, setterVisibility = JsonAutoDetect.Visibility.NONE)

public class InsilicoMolecule implements Serializable, Cloneable {

    private static final long serialVersionUID = 1L;

    private boolean isValid;
    private boolean explicitHydrogen;

    private String Name;
    private String CAS;
    private String SMILES;
    private String inputSMILES;

    private InsilicoMoleculeMessages errors, warnings;

    private InsilicoMoleculeCache MoleculeCache = new InsilicoMoleculeCache();

    /**
     * Constructor for empty molecule
     */
    public InsilicoMolecule() {
        isValid = false;
        explicitHydrogen = false;
        Name = "";
        CAS = "";
        SMILES = "";
        inputSMILES = "";
        errors = new InsilicoMoleculeMessages();
        warnings = new InsilicoMoleculeMessages();
        ClearCache();
    }

    /**
     * Clear all cached information
     */
    public void ClearCache(){
        MoleculeCache.ClearCache();
    }

    /**
     * Clear all cached information except the molecule's structure
     */
    public void ClearCachePreserveStructure() {
        MoleculeCache.ClearCachePreserveStructure();
    }


    public Object Clone() throws CloneNotSupportedException {
        InsilicoMolecule mol = (InsilicoMolecule) super.clone();
        mol.errors = (InsilicoMoleculeMessages) this.errors.Clone();
        mol.warnings = (InsilicoMoleculeMessages) this.warnings.Clone();
        mol.MoleculeCache = (InsilicoMoleculeCache) this.MoleculeCache.clone();
        mol.ClearCache();
        return mol;
    }

    // Getters and setters for all cached data

    /**
     *
     * @return
     * @throws InvalidMoleculeException
     */
    public IAtomContainer GetStructure() throws InvalidMoleculeException {

        if((!isValid) || (SMILES.isEmpty())){
            String err = String.format(StringSelectorCore.getString("ismolecule_invalid_molecule_exception"), SMILES);
            log.warn(err);
            throw new InvalidMoleculeException();
        }

        return MoleculeCache.GetStructure(SMILES, explicitHydrogen);
    }

    public double GetMolecularWeight() throws InvalidMoleculeException {
        return MoleculeCache.GetMolecularWeight(SMILES);
    }

    public RingSet GetSSSR() throws InvalidMoleculeException {

        if((!isValid) || (SMILES.isEmpty())){
            String err = String.format(StringSelectorCore.getString("ismolecule_invalid_molecule_exception"), SMILES);
            log.warn(err);
            throw new InvalidMoleculeException();
        }
        return MoleculeCache.GetSSSR(SMILES, explicitHydrogen);

    }

    public RingSet GetAllRings() throws InvalidMoleculeException{

        if((!isValid) || (SMILES.isEmpty())){
            String err = String.format(StringSelectorCore.getString("ismolecule_invalid_molecule_exception"), SMILES);
            log.warn(err);
            throw new InvalidMoleculeException();
        }
        return MoleculeCache.GetAllRings(SMILES, explicitHydrogen, warnings, errors);
    }

    public ArrayList<Descriptor> GetBasicDescriptors() throws InvalidMoleculeException {
        return MoleculeCache.getBasicDescriptors(this);
    }

    public Descriptor GetBasicDescriptorByName(String Name) throws InvalidMoleculeException {
        for (Descriptor d : this.GetBasicDescriptors())
            if (d.getName().equalsIgnoreCase(Name))
                return d;
        return null;
    }

    public boolean HasSimilarityDescriptors() {
        return MoleculeCache.HasSimilarityDescriptors();
    }

    public SimilarityDescriptors GetSimilarityDescriptors() {return MoleculeCache.GetSimilarityDescriptors(this);}
    public void SetSimilarityDescriptors(SimilarityDescriptors similarityDescriptors) {
        MoleculeCache.SetSimilarityDescriptors(similarityDescriptors);
    }


    public boolean HasACF(){
        return MoleculeCache.HasACF();
    }
    public ACFItemList  GetACF(){
        return MoleculeCache.GetACF();
    }

    public void SetACF(ACFItemList ACFItems){
        MoleculeCache.SetACF(ACFItems);
    }

    public AlertList GetAlerts(){return MoleculeCache.GetAlerts();}

    public void PurgeAlerts(){
        MoleculeCache.PurgeAlerts();
    }

    public void AddAlert(Alert alert){
        MoleculeCache.AddAlert(alert);
    }

    public void AddAlert(AlertList alert) {
        AlertList alertList = MoleculeCache.GetAlerts();
        for (Alert a: alert.getSAList())
            alertList.add(a);
    }

    private MoleculeMatrix GetMatrix(Class MatrixClass) throws GenericFailureException {

        return MoleculeCache.GetMatrix(MatrixClass, SMILES, explicitHydrogen);

    }

    /**
     * Get Adjaceny Matrix
     * @return
     * @throws GenericFailureException
     */
    public int[][] GetMatrixAdjacency() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(AdjacencyMatrix.class, SMILES, explicitHydrogen).getBidimensionalIntMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), AdjacencyMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get augmented Bonds matrix
     * @return
     * @throws GenericFailureException
     */
    public double[][] GetMatrixBondAugmented() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(BondAugMatrix.class, SMILES, explicitHydrogen).getBidimensionalDoubleMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), BondAugMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get Burder Matrix
     * @return
     * @throws GenericFailureException
     */
    public double[][] GetMatrixBurden() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(BurdenMatrix.class, SMILES, explicitHydrogen).getBidimensionalDoubleMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), BurdenMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get augmented connection matrix
     * @return
     * @throws GenericFailureException
     */
    public double[][] GetMatrixConnectionAugmented() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(ConnectionAugMatrix.class, SMILES, explicitHydrogen).getBidimensionalDoubleMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), ConnectionAugMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get Distance/Detour matrix.
     * <p>
     * The matrix enumerates every simple path between each pair of atoms, so its cost grows exponentially with
     * the cyclomatic number of the structure. Highly cyclic structures such as fullerenes are rejected before
     * the calculation starts, see {@link MoleculeUtilities#MAX_CYCLOMATIC_NUMBER_FOR_PATHS}.
     *
     * @return
     * @throws GenericFailureException if the matrix cannot be built, or the structure is too cyclic for it
     */
    public double[][] GetMatrixDistanceDetour() throws GenericFailureException{
        RejectIfTooCyclicForPaths();
        try {
            return MoleculeCache.GetMatrix(DistanceDetourMatrix.class, SMILES, explicitHydrogen).getBidimensionalDoubleMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), DistanceDetourMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Rejects structures whose cyclomatic number is too high for an exhaustive enumeration of the paths.
     * Descriptors that rely on such an enumeration call this before starting, so that the molecule fails fast
     * with a readable reason instead of keeping the calculation busy for an unusable amount of time.
     *
     * @throws GenericFailureException if the structure is at or above {@link MoleculeUtilities#MAX_CYCLOMATIC_NUMBER_FOR_PATHS}
     */
    public void RejectIfTooCyclicForPaths() throws GenericFailureException {
        int cyclomaticNumber;
        try {
            cyclomaticNumber = MoleculeUtilities.CyclomaticNumber(this);
        } catch (InvalidMoleculeException ex) {
            throw new GenericFailureException(String.format(
                    StringSelectorCore.getString("ismolecule_invalid_molecule_exception"), SMILES));
        }
        if (cyclomaticNumber >= MoleculeUtilities.MAX_CYCLOMATIC_NUMBER_FOR_PATHS) {
            String msg = String.format(StringSelectorCore.getString("ismolecule_cyclomatic_too_high"),
                    cyclomaticNumber, MoleculeUtilities.MAX_CYCLOMATIC_NUMBER_FOR_PATHS);
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get Edge Adjacency and Edge Degree matrices
     * @return
     * @throws GenericFailureException
     */
    public double[][][] GetMatrixEdgeAdjacency() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(EdgeAdjacencyMatrix.class, SMILES, explicitHydrogen).getThreedimensionalDoubleMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), EdgeAdjacencyMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get Topological Distance Matrix
     * @return
     * @throws GenericFailureException
     */
    public int[][] GetMatrixTopologicalDistance() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(TopoDistanceMatrix.class, SMILES, explicitHydrogen).getBidimensionalIntMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), TopoDistanceMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get topologica distance matrix with H-filled structure
     * @return
     * @throws GenericFailureException
     */
    public double[][] GetMatrixTopologicalDistanceHFilled() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(TopoDistanceMatrixHFilled.class, SMILES, explicitHydrogen).getBidimensionalDoubleMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), TopoDistanceMatrixHFilled.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get Laplace Matrix
     * @return
     * @throws GenericFailureException
     */
    public int[][] GetMatrixLaplace() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(LaplaceMatrix.class, SMILES, explicitHydrogen).getBidimensionalIntMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), LaplaceMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    /**
     * Get Barysz Matrix
     * @return
     * @throws GenericFailureException
     */
    public double[][][] GetMatrixBarysz() throws GenericFailureException{
        try {
            return MoleculeCache.GetMatrix(BaryszMatrix.class, SMILES, explicitHydrogen).getThreedimensionalDoubleMatrix();
        } catch (MatrixNotSupportedException ex){
            String msg =String.format(StringSelectorCore.getString("ismolecule_convert_matrix_error"), BaryszMatrix.class.getSimpleName());
            log.warn(msg);
            throw new GenericFailureException(msg);
        }
    }

    // GETTERS AND SETTERS FOR INSILICO MOLECULE PROPERTIES
    /**
     * Marks the molecule as valid (i.e. it has been correctly parsed and
     * initialized)
     */
    public void MarkAsValid() {
        isValid = true;
    }


    /**
     * Marks the molecule as invalid (i.e. it has not been correctly parsed and
     * initialized)
     */
    public void MarkAsInvalid() {
        isValid = false;
    }


    /**
     * Returns the molecule Id or an empty string if it has not been set
     * @return Id of the molecule
     */
    public String GetId() {
        return Name;
    }


    /**
     * Returns the molecule CAS or an empty string if it has not been set
     * @return CAS of the molecule
     */
    public String GetCAS() {
        return CAS;
    }


    /**
     * Returns the molecule SMILES or an empty string if it has not been set
     * @return SMILES of the molecule
     */
    public String GetSMILES() {
        return SMILES;
    }


    /**
     * Sets the Id for the molecule
     * @param newId Id for the molecule
     */
    public void SetId(String newId) {
        this.Name = newId;
    }


    /**
     * Sets the CAS for the molecule
     * @param newCAS CAS for the molecule
     */
    public void SetCAS(String newCAS) {
        this.CAS = newCAS;
    }


    /**
     * Sets the SMILES for the molecule.
     * Cached data are discarded as not updated anymore.
     *
     * @param newSMILES SMILES for the molecule
     */
    public void SetSMILES(String newSMILES) {
        this.SMILES = newSMILES;
        MoleculeCache.ClearCache();
    }


    /**
     * Sets the SMILES for the molecule together with its given CDK structure.
     * The provided structure (IAtomContainer) should be provided without explicit hydrogen atoms (within the core,
     * this always happens, the method is called after SMILES or MDL parsing, where the molecule is always
     * normalized including stripping explicit Hs). Some rare cases (like isotopes) still have some explicit H atoms
     * in the structure, but they still count as H-depleted structures for our purposes.
     *
     * @param newSMILES SMILES for the molecule
     * @param structure CDK structure for the molecule
     */
    public void SetSMILESAndStructure(String newSMILES, IAtomContainer structure) {
        this.SMILES = newSMILES;
        MoleculeCache.ClearCache();
        MoleculeCache.SetStructure(structure);
        this.explicitHydrogen = false;
    }


    /**
     * Returns if the molecule object has a valid structure or not.<p>
     * A false value means that the molecule has not been initialized or
     * that some conversion from a file format has failed to produce a
     * valid structure.
     *
     * @return true if the molecule has a valid structure, false otherwise
     */
    public boolean IsValid() {
        return isValid;
    }


    /**
     * Returns the error messages for this molecule.
     * @return the error messages for this molecule
     */
    public InsilicoMoleculeMessages GetErrors() {
        return errors;
    }


    /**
     * Returns the warning messages for this molecule.
     * @return the warning messages for this molecule
     */
    public InsilicoMoleculeMessages GetWarnings() {
        return warnings;
    }


    /**
     * Adds a new error message
     * @param message error as String
     */
    public void AddError(String message) {
        errors.AddMessage(message);
    }


    /**
     * Adds a new error warning
     * @param message warning as String
     */
    public void AddWarning(String message) {
        warnings.AddMessage(message);
    }


    /**
     * Returns the flag for explicit hydrogen CDK structure generation
     * @return the ExplicitHydrogen flag
     */
    public boolean IsExplicitHydrogen() {
        return explicitHydrogen;
    }


    /**
     * Sets the flag for explicit hydrogen CDK structure generation.
     * Cached data are discarded as not updated anymore.
     *
     * @param ExplicitHydrogen the ExplicitHydrogen flag to set
     */
    public void SetExplicitHydrogen(boolean ExplicitHydrogen) {

        if (ExplicitHydrogen != this.explicitHydrogen) {
            this.explicitHydrogen = ExplicitHydrogen;
            // we clear the cache but keep the structures (H-depleted and H-filled structures are maintained in separate
            // cached objects). This way we are sure no matrix or SSSR calculated previously on a different H status is
            // stored in the cache.
            this.ClearCachePreserveStructure();
        }
    }

    public String getInputSMILES() {
        return inputSMILES;
    }

    public void setInputSMILES(String inputSMILES) {
        this.inputSMILES = inputSMILES;
    }
}
