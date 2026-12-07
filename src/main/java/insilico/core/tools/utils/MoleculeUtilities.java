package insilico.core.tools.utils;

import insilico.core.exception.InvalidMoleculeException;
import insilico.core.molecule.InsilicoMolecule;
import org.openscience.cdk.CDKConstants;
import org.openscience.cdk.interfaces.IAtom;
import org.openscience.cdk.interfaces.IAtomContainer;
import org.openscience.cdk.interfaces.IBond;
import org.openscience.cdk.interfaces.IRing;

import java.util.List;

/**
 * General utilities for chemical/molecular purposes.
 *
 * @author Alberto Manganaro (a.manganaro@kode-solutions.net)
 */
public class MoleculeUtilities {

    public static double Bond2Double(IBond bond) {

        double retVal = 0;
        IBond.Order bondOrder = bond.getOrder();

        if (bond.getFlag(CDKConstants.ISAROMATIC))
            retVal = 1.5;
        else {
            if(bondOrder == IBond.Order.SINGLE)
                retVal = 1;
            if(bondOrder == IBond.Order.DOUBLE)
                retVal = 2;
            if(bondOrder == IBond.Order.TRIPLE)
                retVal = 3;
            if(bondOrder == IBond.Order.QUADRUPLE)
                retVal = 4;
        }

        return retVal;
    }

    /**
     * Calculates the total bond order of a given atom. Aromatic bonds are
     * counted as 1.5 thus the value can be a floating point number.
     * @param atom IAtom object for the atom to be checked
     * @param molecule source Molecule object for the atom
     * @return the value of the total bond order
     */
    public static double GetTotalBondOrder(IAtom atom, IAtomContainer molecule){

        double bondOrder = 0;
        List<IBond> bonds = molecule.getConnectedBondsList(atom);

        for(IBond bond : bonds){
            if(bond.getFlag(CDKConstants.ISAROMATIC)){
                bondOrder += 1.5;
                continue;
            }
            if(bond.getOrder() == IBond.Order.SINGLE){
                bondOrder += 1;
                continue;
            }
            if(bond.getOrder() == IBond.Order.DOUBLE){
                bondOrder += 2;
                continue;
            }
            if(bond.getOrder() == IBond.Order.TRIPLE){
                bondOrder += 3;
                continue;
            }
            if(bond.getOrder() == IBond.Order.QUADRUPLE){
                bondOrder += 4;
            }
        }

        return bondOrder;
    }

    /**
     * Determines if a ring is aromatic (all of its atoms are set as aromatic).
     * @param ring CDK Ring object to be checked
     * @return True if all ring's atoms are aromatic
     */
    public static boolean IsRingAromatic(IRing ring){

        boolean isAromatic = true;
        for(IBond bond: ring.bonds()){
            if(!(bond.getFlag(CDKConstants.ISAROMATIC))){
                isAromatic = false;
                break;
            }
        }
        return isAromatic;
    }

    /**
     * Threshold on the cyclomatic number above which path enumerating descriptors are not calculated.
     * Measured on the fullerene series, the worst case at a given cyclomatic number: C36 (C = 19) keeps a model
     * busy for more than 15 minutes, while C30 (C = 16) takes about 155 seconds. The highest value found over
     * the 217667 molecules of all the training sets is 17, so the threshold rejects no molecule we calculate
     * today.
     *
     * @see #CyclomaticNumber(InsilicoMolecule)
     */
    public static final int MAX_CYCLOMATIC_NUMBER_FOR_PATHS = 18;

    /**
     * Calculates the cyclomatic number of the structure, {@code C = m - n + c}, where {@code m} is the number of
     * bonds, {@code n} the number of atoms and {@code c} the number of connected components. It counts the
     * independent cycles: 0 for an acyclic structure, 1 for benzene, 2 for naphthalene.
     * <p>
     * It is meant to screen molecules before the calculation of ring or path based descriptors that could lead
     * to endless calculation: the cost of enumerating paths grows exponentially with this number, while it
     * grows only quadratically with the number of atoms. Reject the molecule when the value reaches
     * {@link #MAX_CYCLOMATIC_NUMBER_FOR_PATHS}.
     *
     * @param mol molecule to measure
     * @return the cyclomatic number of the structure
     * @throws InvalidMoleculeException if the molecule cannot be converted
     */
    public static int CyclomaticNumber(InsilicoMolecule mol) throws InvalidMoleculeException {

        int m = mol.GetStructure().getBondCount();
        int n = mol.GetStructure().getAtomCount();
        // Connected components: one more than the dots separating them in the SMILES
        int c = (int) mol.GetSMILES().chars().filter(ch -> ch == '.').count() + 1;

        return (m-n+c);
    }
}
