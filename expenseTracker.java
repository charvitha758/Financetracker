import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Scanner;

public class expenseTracker {

    // ✅ Change these according to your DB
    private static final String URL = "jdbc:postgresql://localhost:5432/expense_db";
    private static final String USER = "postgres";
    private static final String PASS = "0000";

    public static void main(String[] args) {
        createTableIfNotExists();

        try (Scanner sc = new Scanner(System.in)) {
            while (true) {
                System.out.println("\n=== EXPENSE TRACKER (JDBC + PostgreSQL) ===");
                System.out.println("1) Add Income");
                System.out.println("2) Add Expense");
                System.out.println("3) View Transactions");
                System.out.println("4) Update Transaction");
                System.out.println("5) Delete Transaction");
                System.out.println("6) Reports (Balance / Monthly / Category)");
                System.out.println("0) Exit");
                System.out.print("Choose: ");

                int choice = readInt(sc);

                switch (choice) {
                    case 1 -> addTransaction(sc, "INCOME");
                    case 2 -> addTransaction(sc, "EXPENSE");
                    case 3 -> viewTransactions(sc);
                    case 4 -> updateTransaction(sc);
                    case 5 -> deleteTransaction(sc);
                    case 6 -> reportsMenu(sc);
                    case 0 -> {
                        System.out.println("Bye 👋");
                        return;
                    }
                    default -> System.out.println("Invalid choice!");
                }
            }
        }
    }

    // ---------------- DB CONNECTION ----------------
    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }

    // ---------------- TABLE CREATE ----------------
    private static void createTableIfNotExists() {
        String sql = """
                CREATE TABLE IF NOT EXISTS transactions (
                    id SERIAL PRIMARY KEY,
                    type VARCHAR(10) NOT NULL CHECK (type IN ('INCOME', 'EXPENSE')),
                    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
                    category VARCHAR(50) NOT NULL,
                    description VARCHAR(255),
                    txn_date DATE NOT NULL
                );
                """;
        try (Connection con = getConnection();
             Statement st = con.createStatement()) {
            st.execute(sql);
        } catch (SQLException e) {
            System.out.println("❌ Error creating table: " + e.getMessage());
        }
    }

    // ---------------- ADD TRANSACTION ----------------
    private static void addTransaction(Scanner sc, String type) {//here the scanner sc is written to further execute other lines in this method as it hav sc.nextLine method
        System.out.println("\n--- Add " + type + " ---");
        System.out.print("Amount: ");
        BigDecimal amount = readBigDecimal(sc);

        System.out.print("Category (e.g., Food/Travel/Salary): ");
        String category = sc.nextLine().trim();

        System.out.print("Description (optional): ");
        String description = sc.nextLine().trim();
        if (description.isBlank()) description = null;

        System.out.print("Date (YYYY-MM-DD) (press Enter for today): ");
        String dateStr = sc.nextLine().trim();
        LocalDate date = dateStr.isBlank() ? LocalDate.now() : LocalDate.parse(dateStr);//if string is entered it is converted to date format

        String sql = "INSERT INTO transactions(type, amount, category, description, txn_date) VALUES(?,?,?,?,?)";

        try (Connection con = getConnection()) {
            con.setAutoCommit(false);//it is set to false to stop saving changes automaticallly

            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, type);
                ps.setBigDecimal(2, amount);
                ps.setString(3, category);

                if (description == null) ps.setNull(4, Types.VARCHAR);
                else ps.setString(4, description);

                ps.setDate(5, Date.valueOf(date));

                int rows = ps.executeUpdate();
                con.commit();//now the changes are saved manually
                System.out.println("✅ Saved! Rows inserted: " + rows);

            } catch (SQLException ex) {
                con.rollback();//if error occurs it will rollback
                System.out.println("❌ Failed to save. Rolled back. Reason: " + ex.getMessage());
            } finally {
                con.setAutoCommit(true);// it is again set back to true
            }

        } catch (SQLException e) {
            System.out.println("❌ DB error: " + e.getMessage());
        }
    }

    // ---------------- VIEW TRANSACTIONS ----------------
    private static void viewTransactions(Scanner sc) {
        System.out.println("\n--- View Transactions ---");
        System.out.println("1) View All");
        System.out.println("2) Filter by Type (INCOME/EXPENSE)");
        System.out.println("3) Filter by Month (YYYY-MM)");
        System.out.print("Choose: ");

        int opt = readInt(sc);

        switch (opt) {
            case 1 -> {
                String sql1 = "SELECT * FROM transactions ORDER BY txn_date DESC";


                try (Connection con = getConnection();
                     PreparedStatement ps = con.prepareStatement(sql1);
                     ResultSet rs = ps.executeQuery()) {

                    printResult(rs);

                } catch (SQLException e) {
                    System.out.println("Error: " + e.getMessage());
                }
                break;
            }

            case 2 -> {

                System.out.print("Type (INCOME/EXPENSE): ");
                String type = sc.nextLine().trim().toUpperCase();

                String sql2 = "SELECT * FROM transactions WHERE type = ? ORDER BY txn_date DESC";

                try (Connection con = getConnection();
                     PreparedStatement ps = con.prepareStatement(sql2)) {

                    ps.setString(1, type);

                    ResultSet rs = ps.executeQuery();

                    printResult(rs);

                } catch (SQLException e) {
                    System.out.println("Error: " + e.getMessage());
                }
            }
            case 3 -> {
                System.out.print("Month (YYYY-MM): ");
                YearMonth ym = YearMonth.parse(sc.nextLine().trim());
                LocalDate start = ym.atDay(1);//it creates the 1st day of entered month
                LocalDate end = ym.atEndOfMonth();//it creates the last day of entered month

                String sql3 = "SELECT * FROM transactions WHERE txn_date BETWEEN ? AND ? ORDER BY txn_date DESC";
                try(Connection con = getConnection();
                PreparedStatement ps = con.prepareStatement(sql3)){
                    ps.setDate(1, java.sql.Date.valueOf(start));
                    ps.setDate(2, java.sql.Date.valueOf(end));
                    ResultSet rs = ps.executeQuery();
                    printResult(rs);
                }
                catch (SQLException e) {
                    System.out.println("Error: " + e.getMessage());
                }
            }
        }
    }



    // ---------------- UPDATE TRANSACTION (FIXED) ----------------
    //in update transaction we first read all the data by sql and display it and then again update it
    private static void updateTransaction(Scanner sc) {
        System.out.println("\n--- Update Transaction ---");
        System.out.print("Enter Transaction ID to update: ");
        int id = readInt(sc);

        // 1) Fetch current row
        String selectSql = "SELECT * FROM transactions WHERE id = ?";
        String currentType;//here we are doing this to store data because we can't continue storing so long in result set so we take into variables
        BigDecimal currentAmount;
        String currentCategory;
        String currentDesc;
        LocalDate currentDate;

        try (Connection con = getConnection();
             PreparedStatement ps = con.prepareStatement(selectSql)) {

            ps.setInt(1, id);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    System.out.println("❌ No transaction found with ID: " + id);
                    return;
                }
                currentType = rs.getString("type");
                currentAmount = rs.getBigDecimal("amount");
                currentCategory = rs.getString("category");
                currentDesc = rs.getString("description");
                currentDate = rs.getDate("txn_date").toLocalDate();
            }

        } catch (SQLException e) {
            System.out.println("❌ Error fetching record: " + e.getMessage());
            return;
        }

        System.out.println("Current => " + currentDate + " | " + currentType + " | " + currentAmount
                + " | " + currentCategory + " | " + (currentDesc == null ? "" : currentDesc));

        // 2) Take new inputs (Enter = keep old)
        System.out.print("New amount (press Enter to keep same): ");
        String amtStr = sc.nextLine().trim();
        BigDecimal newAmount = amtStr.isBlank() ? currentAmount : new BigDecimal(amtStr);

        System.out.print("New category (press Enter to keep same): ");
        String catStr = sc.nextLine().trim();
        String newCategory = catStr.isBlank() ? currentCategory : catStr;

        System.out.print("New description (press Enter to keep same, type '-' to clear): ");
        String descStr = sc.nextLine();
        String newDesc;
        if (descStr.trim().isEmpty()) newDesc = currentDesc;       // keep
        else if (descStr.trim().equals("-")) newDesc = null;       // clear
        else newDesc = descStr.trim();                             // update

        System.out.print("New date YYYY-MM-DD (press Enter to keep same): ");
        String dateStr = sc.nextLine().trim();
        LocalDate newDate = dateStr.isBlank() ? currentDate : LocalDate.parse(dateStr);

        // 3) Update
        String updateSql = "UPDATE transactions SET amount=?, category=?, description=?, txn_date=? WHERE id=?";

        try (Connection con = getConnection();
             PreparedStatement ps = con.prepareStatement(updateSql)) {

            ps.setBigDecimal(1, newAmount);
            ps.setString(2, newCategory);

            if (newDesc == null) ps.setNull(3, Types.VARCHAR);
            else ps.setString(3, newDesc);

            ps.setDate(4, Date.valueOf(newDate));
            ps.setInt(5, id);

            int rows = ps.executeUpdate();
            System.out.println(rows > 0 ? "✅ Updated successfully." : "❌ Update failed.");

        } catch (SQLException e) {
            System.out.println("❌ Update error: " + e.getMessage());
        }
    }

    // ---------------- DELETE ----------------
    private static void deleteTransaction(Scanner sc) {
        System.out.println("\n--- Delete Transaction ---");
        System.out.print("Enter Transaction ID to delete: ");
        int id = readInt(sc);

        String sql = "DELETE FROM transactions WHERE id = ?";

        try (Connection con = getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, id);
            int rows = ps.executeUpdate();//it returns the number of rows deleted sometimes we write directly when it is not needed
            System.out.println(rows > 0 ? "✅ Deleted." : "❌ No transaction found.");

        } catch (SQLException e) {
            System.out.println("❌ Delete error: " + e.getMessage());
        }
    }

    // ---------------- REPORTS ----------------
    private static void reportsMenu(Scanner sc) {
        while (true) {
            System.out.println("\n--- Reports ---");
            System.out.println("1) Balance");
            System.out.println("2) Monthly Summary (YYYY-MM)");
            System.out.println("3) Category-wise Expense (YYYY-MM)");
            System.out.println("0) Back");
            System.out.print("Choose: ");

            int ch = readInt(sc);

            switch (ch) {
                case 1 -> showBalance();
                case 2 -> {
                    System.out.print("Enter month (YYYY-MM): ");
                    showMonthlySummary(YearMonth.parse(sc.nextLine().trim()));
                }
                case 3 -> {
                    System.out.print("Enter month (YYYY-MM): ");
                    showCategoryWiseExpense(YearMonth.parse(sc.nextLine().trim()));
                }
                case 0 -> { return; }
                default -> System.out.println("Invalid choice!");
            }
        }
    }

    private static void showBalance() {
        String incomeSql = "SELECT COALESCE(SUM(amount),0) FROM transactions WHERE type='INCOME'";//if there are no income tables then it gives null so coalesce replace null with 0 otherwise it gives sum COALESCE(NULL,0) → 0
        String expenseSql = "SELECT COALESCE(SUM(amount),0) FROM transactions WHERE type='EXPENSE'";

        try (Connection con = getConnection();
             Statement st = con.createStatement()) {//statement dont take parameters like prepared and we are using it here because we dont have placeholders

            BigDecimal income = BigDecimal.ZERO;
            BigDecimal expense = BigDecimal.ZERO;

            try (ResultSet rs = st.executeQuery(incomeSql)) {
                if (rs.next()) income = rs.getBigDecimal(1);//getbigdecimal 1 means get the value from 1st column
            }
            try (ResultSet rs = st.executeQuery(expenseSql)) {
                if (rs.next()) expense = rs.getBigDecimal(1);
            }

            System.out.println("\n--- BALANCE ---");
            System.out.println("Total Income : " + income);
            System.out.println("Total Expense: " + expense);
            System.out.println("Balance      : " + income.subtract(expense));

        } catch (SQLException e) {
            System.out.println("❌ Report error: " + e.getMessage());
        }
    }
//monthly summmary works like we add the income and expense according to type from start to end of month and then we store income and expense value in variables
    private static void showMonthlySummary(YearMonth ym) {
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        String sql = """
                SELECT type, COALESCE(SUM(amount),0) AS total
                FROM transactions
                WHERE txn_date BETWEEN ? AND ?
                GROUP BY type
                """;

        try (Connection con = getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setDate(1, Date.valueOf(start));
            ps.setDate(2, Date.valueOf(end));

            BigDecimal income = BigDecimal.ZERO;
            BigDecimal expense = BigDecimal.ZERO;

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String type = rs.getString("type");
                    BigDecimal total = rs.getBigDecimal("total");
                    if ("INCOME".equals(type)) income = total;
                    if ("EXPENSE".equals(type)) expense = total;
                }
            }

            System.out.println("\n--- MONTHLY SUMMARY (" + ym + ") ---");
            System.out.println("Income : " + income);
            System.out.println("Expense: " + expense);
            System.out.println("Net    : " + income.subtract(expense));

        } catch (SQLException e) {
            System.out.println("❌ Monthly report error: " + e.getMessage());
        }
    }

    private static void showCategoryWiseExpense(YearMonth ym) {
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        String sql = """
                SELECT category, COALESCE(SUM(amount),0) AS total
                FROM transactions
                WHERE type='EXPENSE' AND txn_date BETWEEN ? AND ?
                GROUP BY category
                ORDER BY total DESC
                """;

        try (Connection con = getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setDate(1, Date.valueOf(start));
            ps.setDate(2, Date.valueOf(end));

            System.out.println("\n--- CATEGORY-WISE EXPENSE (" + ym + ") ---");
            System.out.println("CATEGORY       | TOTAL");
            System.out.println("-----------------------");

            boolean any = false;
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    any = true;
                    System.out.printf("%-14s | %s%n",
                            rs.getString("category"),
                            rs.getBigDecimal("total"));
                }
            }
            if (!any) System.out.println("No expense data for this month.");

        } catch (SQLException e) {
            System.out.println("❌ Category report error: " + e.getMessage());
        }
    }

    // ---------------- INPUT HELPERS ----------------
    private static int readInt(Scanner sc) {
        while (true) {
            String s = sc.nextLine().trim();
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException e) {
                System.out.print("Enter a valid number: ");
            }
        }
    }
    private static void printResult(ResultSet rs) throws SQLException {

        System.out.println("\nID | DATE       | TYPE    | AMOUNT   | CATEGORY   | DESCRIPTION");
        System.out.println("---------------------------------------------------------------");

        boolean found = false;

        while (rs.next()) {
            found = true;

            int id = rs.getInt("id");
            LocalDate date = rs.getDate("txn_date").toLocalDate();
            String type = rs.getString("type");
            BigDecimal amount = rs.getBigDecimal("amount");
            String category = rs.getString("category");
            String desc = rs.getString("description");

            System.out.printf("%-2d | %-10s | %-7s | %-8s | %-10s | %s%n",
                    id, date, type, amount, category, (desc == null ? "" : desc));
        }

        if (!found) System.out.println("No transactions found.");
    }
    private static BigDecimal readBigDecimal(Scanner sc) {
        while (true) {
            String s = sc.nextLine().trim();
            try {
                BigDecimal val = new BigDecimal(s);
                if (val.compareTo(BigDecimal.ZERO) <= 0) {
                    System.out.print("Amount must be > 0. Enter again: ");
                    continue;
                }
                return val;
            } catch (Exception e) {
                System.out.print("Enter a valid amount: ");
            }
        }
    }
}
