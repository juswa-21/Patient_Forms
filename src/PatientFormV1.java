import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigInteger;
import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Patient Information - Data Entry Form (VARIATION 1)
 * Java Swing + MariaDB (JDBC).
 * Smart counter implemented with STANDARD CODE (loops and String methods, no regex).
 *
 * Smart counter rule: the LAST group of digits in the code is incremented by one,
 * keeping its leading zeros and every other character exactly as it was.
 *   0023 -> 0024          333ZZ -> 334ZZ          ABC145DEF -> ABC146DEF
 *   001ABC123XYZ -> 001ABC124XYZ                  AA33CC44EZ003 -> AA33CC44EZ004
 */
public class PatientFormV1 extends JFrame {

    // ---------- database settings ----------
    static final String DB_URL  = "jdbc:mariadb://localhost:3306/patient_db";
    static final String DB_USER = "patient_app";
    static final String DB_PASS = "patient_pass";
    static final String FIRST_CODE = "0001";          // used when the table is empty

    // ---------- form components ----------
    final JTextField txtCode = new JTextField(12);
    final JTextField txtLast = new JTextField(16);
    final JTextField txtFirst = new JTextField(16);
    final JTextField txtMI = new JTextField(2);
    final JSpinner spBirth = new JSpinner(new SpinnerDateModel());
    final JComboBox<String> cbGender = new JComboBox<>(new String[]{"Male", "Female", "Other"});
    final JComboBox<String> cbCivil = new JComboBox<>(new String[]{"Single", "Married", "Widowed", "Separated", "Divorced"});
    final JComboBox<String> cbBlood = new JComboBox<>(new String[]{"", "A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-"});
    final JTextField txtContact = new JTextField(14);
    final JTextField txtEmail = new JTextField(20);
    final JTextArea txtAddress = new JTextArea(2, 20);
    final JTextField txtEmgName = new JTextField(20);
    final JTextField txtEmgNo = new JTextField(14);
    final JTextField txtAllergies = new JTextField(20);

    final DefaultTableModel model = new DefaultTableModel(new String[]{
            "Code", "Last Name", "First Name", "MI", "Birth Date", "Gender", "Civil Status",
            "Blood", "Contact No.", "Email", "Address", "Emergency Contact", "Emergency No.", "Allergies"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    final JTable table = new JTable(model);
    final JLabel lblStatus = new JLabel(" Ready");
    final SimpleDateFormat ymd = new SimpleDateFormat("yyyy-MM-dd");

    JButton btnNew, btnSave, btnUpdate, btnDelete, btnClear, btnRefresh;

    // =====================================================================
    //  SMART COUNTER  -  standard code (no regex)
    // =====================================================================
    /**
     * Returns the code that follows {@code last}.
     * Finds the last run of digits by scanning from the right, adds 1 to it
     * (preserving the zero padding) and glues the untouched parts back together.
     */
    public static String nextCode(String last) {
        if (last == null || last.trim().isEmpty()) {
            return FIRST_CODE;
        }
        last = last.trim();

        // 1. find the position of the right-most digit
        int end = -1;
        for (int i = last.length() - 1; i >= 0; i--) {
            char c = last.charAt(i);
            if (c >= '0' && c <= '9') { end = i; break; }
        }
        if (end == -1) {                       // no digits at all, e.g. "ABC" -> "ABC001"
            return last + "001";
        }

        // 2. walk left to find where that run of digits begins
        int start = end;
        while (start > 0 && last.charAt(start - 1) >= '0' && last.charAt(start - 1) <= '9') {
            start--;
        }

        // 3. add one (BigInteger so very long digit runs never overflow)
        String digits = last.substring(start, end + 1);
        String incremented = new BigInteger(digits).add(BigInteger.ONE).toString();

        // 4. restore the leading zeros ("0023" -> "0024", "009" -> "010")
        StringBuilder padded = new StringBuilder();
        for (int i = incremented.length(); i < digits.length(); i++) {
            padded.append('0');
        }
        padded.append(incremented);

        // 5. prefix + new number + suffix
        return last.substring(0, start) + padded + last.substring(end + 1);
    }

    // =====================================================================
    //  DATABASE ACCESS
    // =====================================================================
    Connection connect() throws SQLException {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
    }

    /** Code of the most recently added row, or null when the table is empty. */
    String lastCodeInDatabase(Connection con) throws SQLException {
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT patient_code FROM patient ORDER BY entry_no DESC LIMIT 1")) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    boolean codeExists(Connection con, String code) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM patient WHERE patient_code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    /** Next free code = counter applied to the last row (skips codes that already exist). */
    String generateNextCode() throws SQLException {
        try (Connection con = connect()) {
            String code = nextCode(lastCodeInDatabase(con));
            while (codeExists(con, code)) {
                code = nextCode(code);
            }
            return code;
        }
    }

    void loadTable() {
        model.setRowCount(0);
        try (Connection con = connect();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM patient ORDER BY entry_no")) {
            while (rs.next()) {
                model.addRow(new Object[]{
                        rs.getString("patient_code"), rs.getString("last_name"), rs.getString("first_name"),
                        rs.getString("middle_initial"), rs.getString("birth_date"), rs.getString("gender"),
                        rs.getString("civil_status"), rs.getString("blood_type"), rs.getString("contact_no"),
                        rs.getString("email"), rs.getString("address"), rs.getString("emergency_name"),
                        rs.getString("emergency_no"), rs.getString("allergies")});
            }
            status(model.getRowCount() + " record(s) loaded.");
        } catch (SQLException ex) {
            error("Cannot load records: " + ex.getMessage());
        }
    }

    // =====================================================================
    //  FORM ACTIONS
    // =====================================================================
    public PatientFormV1() {
        super("Patient Information - Data Entry (Variation 1: Standard Code Counter)");
        buildUi();
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        pack();
        setLocationRelativeTo(null);
        loadTable();
        onNew();
    }

    /** NEW: clears the form and shows the next smart-counter code. */
    void onNew() {
        clearFields();
        try {
            txtCode.setText(generateNextCode());
            status("New record - code " + txtCode.getText() + " generated.");
        } catch (SQLException ex) {
            error("Cannot generate code: " + ex.getMessage());
        }
        table.clearSelection();
        setMode(true);
        txtLast.requestFocusInWindow();
    }

    void onSave() {
        if (!validateFields()) return;
        String sql = "INSERT INTO patient (patient_code,last_name,first_name,middle_initial,birth_date,gender,"
                + "civil_status,blood_type,contact_no,email,address,emergency_name,emergency_no,allergies) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection con = connect(); PreparedStatement ps = con.prepareStatement(sql)) {
            bind(ps, 1);
            ps.executeUpdate();
            loadTable();
            JOptionPane.showMessageDialog(this, "Patient " + txtCode.getText() + " saved.");
            onNew();
        } catch (SQLIntegrityConstraintViolationException dup) {
            error("Code " + txtCode.getText() + " already exists. Press New to get a fresh code.");
        } catch (SQLException ex) {
            error("Save failed: " + ex.getMessage());
        }
    }

    void onUpdate() {
        if (table.getSelectedRow() < 0) { error("Select a record in the table first."); return; }
        if (!validateFields()) return;
        String sql = "UPDATE patient SET last_name=?,first_name=?,middle_initial=?,birth_date=?,gender=?,"
                + "civil_status=?,blood_type=?,contact_no=?,email=?,address=?,emergency_name=?,"
                + "emergency_no=?,allergies=? WHERE patient_code=?";
        try (Connection con = connect(); PreparedStatement ps = con.prepareStatement(sql)) {
            bind(ps, 2);
            ps.setString(14, txtCode.getText());
            ps.executeUpdate();
            loadTable();
            status("Record " + txtCode.getText() + " updated.");
            onNew();
        } catch (SQLException ex) {
            error("Update failed: " + ex.getMessage());
        }
    }

    void onDelete() {
        if (table.getSelectedRow() < 0) { error("Select a record in the table first."); return; }
        int ok = JOptionPane.showConfirmDialog(this, "Delete patient " + txtCode.getText() + "?",
                "Confirm delete", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok != JOptionPane.YES_OPTION) return;
        try (Connection con = connect();
             PreparedStatement ps = con.prepareStatement("DELETE FROM patient WHERE patient_code=?")) {
            ps.setString(1, txtCode.getText());
            ps.executeUpdate();
            loadTable();
            onNew();
        } catch (SQLException ex) {
            error("Delete failed: " + ex.getMessage());
        }
    }

    /** Binds fields to the statement; 'from' is the first parameter index (1 = INSERT with code, 2 = UPDATE). */
    void bind(PreparedStatement ps, int from) throws SQLException {
        int i = 1;
        if (from == 1) ps.setString(i++, txtCode.getText().trim());
        ps.setString(i++, txtLast.getText().trim());
        ps.setString(i++, txtFirst.getText().trim());
        ps.setString(i++, blankToNull(txtMI.getText().trim().toUpperCase()));
        ps.setDate(i++, new java.sql.Date(((Date) spBirth.getValue()).getTime()));
        ps.setString(i++, (String) cbGender.getSelectedItem());
        ps.setString(i++, (String) cbCivil.getSelectedItem());
        ps.setString(i++, blankToNull((String) cbBlood.getSelectedItem()));
        ps.setString(i++, txtContact.getText().trim());
        ps.setString(i++, blankToNull(txtEmail.getText().trim()));
        ps.setString(i++, blankToNull(txtAddress.getText().trim()));
        ps.setString(i++, blankToNull(txtEmgName.getText().trim()));
        ps.setString(i++, blankToNull(txtEmgNo.getText().trim()));
        ps.setString(i, blankToNull(txtAllergies.getText().trim()));
    }

    void showSelectedRow() {
        int r = table.getSelectedRow();
        if (r < 0) return;
        txtCode.setText(val(r, 0));
        txtLast.setText(val(r, 1));
        txtFirst.setText(val(r, 2));
        txtMI.setText(val(r, 3));
        try { spBirth.setValue(ymd.parse(val(r, 4))); } catch (Exception ignored) { }
        cbGender.setSelectedItem(val(r, 5));
        cbCivil.setSelectedItem(val(r, 6));
        cbBlood.setSelectedItem(val(r, 7));
        txtContact.setText(val(r, 8));
        txtEmail.setText(val(r, 9));
        txtAddress.setText(val(r, 10));
        txtEmgName.setText(val(r, 11));
        txtEmgNo.setText(val(r, 12));
        txtAllergies.setText(val(r, 13));
        setMode(false);
        status("Editing record " + txtCode.getText() + ".");
    }

    boolean validateFields() {
        if (txtLast.getText().trim().isEmpty() || txtFirst.getText().trim().isEmpty()) {
            error("Last name and first name are required."); return false;
        }
        if (txtMI.getText().trim().length() > 1) {
            error("Middle initial must be one letter."); return false;
        }
        if (!txtContact.getText().trim().matches("[0-9+\\-() ]{7,20}")) {
            error("Enter a valid contact number (digits, +, -, spaces)."); return false;
        }
        String em = txtEmail.getText().trim();
        if (!em.isEmpty() && !em.matches("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+$")) {
            error("Email address is not valid."); return false;
        }
        if (((Date) spBirth.getValue()).after(new Date())) {
            error("Birth date cannot be in the future."); return false;
        }
        return true;
    }

    // =====================================================================
    //  USER INTERFACE
    // =====================================================================
    void buildUi() {
        spBirth.setEditor(new JSpinner.DateEditor(spBirth, "yyyy-MM-dd"));
        txtCode.setEditable(false);
        txtCode.setFont(new Font(Font.MONOSPACED, Font.BOLD, 16));
        txtCode.setBackground(new Color(255, 250, 205));
        txtAddress.setLineWrap(true);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("Patient Information"));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 6, 4, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        int r = 0;
        addRow(form, g, r++, "Patient Code:", txtCode, "Birth Date:", spBirth);
        addRow(form, g, r++, "Last Name:", txtLast, "Gender:", cbGender);
        addRow(form, g, r++, "First Name:", txtFirst, "Civil Status:", cbCivil);
        addRow(form, g, r++, "Middle Initial:", txtMI, "Blood Type:", cbBlood);
        addRow(form, g, r++, "Contact No.:", txtContact, "Email:", txtEmail);
        addRow(form, g, r++, "Address:", new JScrollPane(txtAddress), "Allergies:", txtAllergies);
        addRow(form, g, r++, "Emergency Contact:", txtEmgName, "Emergency No.:", txtEmgNo);

        btnNew = new JButton("New");
        btnSave = new JButton("Save");
        btnUpdate = new JButton("Update");
        btnDelete = new JButton("Delete");
        btnClear = new JButton("Clear");
        btnRefresh = new JButton("Refresh");
        btnNew.addActionListener(e -> onNew());
        btnSave.addActionListener(e -> onSave());
        btnUpdate.addActionListener(e -> onUpdate());
        btnDelete.addActionListener(e -> onDelete());
        btnClear.addActionListener(e -> onNew());
        btnRefresh.addActionListener(e -> loadTable());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 6));
        for (JButton b : new JButton[]{btnNew, btnSave, btnUpdate, btnDelete, btnClear, btnRefresh}) {
            b.setPreferredSize(new Dimension(95, 30));
            buttons.add(b);
        }

        JPanel top = new JPanel(new BorderLayout());
        JLabel title = new JLabel("PATIENT INFORMATION", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        title.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        top.add(title, BorderLayout.NORTH);
        top.add(form, BorderLayout.CENTER);
        top.add(buttons, BorderLayout.SOUTH);

        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showSelectedRow(); });
        int[] widths = {80, 100, 100, 35, 90, 70, 90, 50, 100, 150, 180, 140, 100, 130};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        JScrollPane sp = new JScrollPane(table);
        sp.setPreferredSize(new Dimension(900, 180));

        setLayout(new BorderLayout(6, 6));
        add(top, BorderLayout.NORTH);
        add(sp, BorderLayout.CENTER);
        lblStatus.setBorder(BorderFactory.createEtchedBorder());
        add(lblStatus, BorderLayout.SOUTH);
    }

    static void addRow(JPanel p, GridBagConstraints g, int row, String l1, Component c1, String l2, Component c2) {
        g.gridy = row;
        g.gridx = 0; g.weightx = 0; p.add(new JLabel(l1), g);
        g.gridx = 1; g.weightx = 0.5; p.add(c1, g);
        g.gridx = 2; g.weightx = 0; p.add(new JLabel(l2), g);
        g.gridx = 3; g.weightx = 0.5; p.add(c2, g);
    }

    // ---------- small helpers ----------
    void setMode(boolean adding) {
        btnSave.setEnabled(adding);
        btnUpdate.setEnabled(!adding);
        btnDelete.setEnabled(!adding);
    }

    void clearFields() {
        txtLast.setText(""); txtFirst.setText(""); txtMI.setText("");
        spBirth.setValue(new Date());
        cbGender.setSelectedIndex(0); cbCivil.setSelectedIndex(0); cbBlood.setSelectedIndex(0);
        txtContact.setText(""); txtEmail.setText(""); txtAddress.setText("");
        txtEmgName.setText(""); txtEmgNo.setText(""); txtAllergies.setText("");
    }

    String val(int r, int c) { Object o = model.getValueAt(r, c); return o == null ? "" : o.toString(); }
    static String blankToNull(String s) { return s == null || s.isEmpty() ? null : s; }
    void status(String s) { lblStatus.setText(" " + s); }
    void error(String s) { status(s); JOptionPane.showMessageDialog(this, s, "Patient Information", JOptionPane.ERROR_MESSAGE); }

    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()); } catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new PatientFormV1().setVisible(true));
    }
}