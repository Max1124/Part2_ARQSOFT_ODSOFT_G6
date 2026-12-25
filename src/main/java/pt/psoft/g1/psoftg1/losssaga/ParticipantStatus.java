package pt.psoft.g1.psoftg1.losssaga;

/** REVERTED rows are kept as tombstones so a late or duplicated LoanLostReported is ignored. */
public enum ParticipantStatus { ACTIVE, REVERTED }
