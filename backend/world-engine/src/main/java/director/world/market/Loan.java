package director.world.market;

import java.time.LocalDate;

/**
 * Terms of a loan.
 *
 * @param wageShare  part of the wage the borrowing club pays, 0-1
 * @param minShare   playing time the borrowing club agrees to, as a share of the minutes
 * @param recall     whether the owner may end it in a transfer window
 * @param option     fee at which the borrowing club may buy, or null
 * @param obligation whether it must buy at the end
 * @param objective  what the player should learn
 */
public record Loan(long fee, double wageShare, double minShare, LocalDate until, boolean recall, Long option, boolean obligation, String objective) {
    public Loan {
        if (fee < 0 || wageShare < 0 || wageShare > 1 || minShare < 0 || minShare > .9 || until == null || option != null && option <= 0 || obligation && option == null) throw new IllegalArgumentException("Check the loan terms: shares between 0 and 1, an end date, and a price if buying is compulsory");
        if (objective == null) objective = "";
    }
}
