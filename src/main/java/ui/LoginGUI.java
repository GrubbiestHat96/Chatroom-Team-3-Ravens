package ui;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionListener;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;

import loginCode.LoginCode;

public class LoginGUI extends JFrame {
	private final CardLayout cardLayout = new CardLayout();
	private final JPanel mainContentPanel = new JPanel(cardLayout);
	private final ActionListener listener;

	JButton navLoginBtn;
	JButton navSignupBtn;
	JButton submitBtn;
	JButton createBtn;

	//fields for the login tab
	JTextField loginUsernameField;
	JPasswordField loginPasswordField;
	JLabel statusLabel;

	//fields for the sign up tab
	JTextField fNameField;
	JTextField lNameField;
	JPasswordField signupPasswordField;
	JLabel label;
	JTextArea passFeedback;

	
	private final Color PRIMARY_COLOR = new Color(40, 87, 125);    // main blue color
	private final Color PRIMARY_DARK = new Color(20, 67, 105);      // active Tab Blue
	private final Color BG_COLOR = new Color(245, 247, 250);        // light gray background
	private final Color CARD_BG = Color.WHITE;
	private final Color TEXT_DARK = new Color(33, 37, 41);

	// Nimai: Passes the signed-in username from the login form to the chat window.
	public LoginGUI(Consumer<String> onLoginSuccess) {
		this.listener = new Controller(this, onLoginSuccess);

		// default user for testing
		LoginCode.storage.put("test", "Password1!");

		setTitle("Ravens Chat Sign In");
		setSize(460, 600);
		setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		setLocationRelativeTo(null);
		setLayout(new BorderLayout());

		// 1. Add the Welcome Banner (North)
		add(welcomeBanner(), BorderLayout.NORTH);

		// 2. Setup CardLayout Views (Center)
		mainContentPanel.setBackground(BG_COLOR);
		mainContentPanel.add(loginPanel(), "LOGIN");
		mainContentPanel.add(newUserPanel(), "SIGNUP");
		add(mainContentPanel, BorderLayout.CENTER);

		// Default view
		switchView("LOGIN");
	}

	//creates the welcome banner
	private JPanel welcomeBanner() {
		JPanel banner = new JPanel();
		banner.setLayout(new BoxLayout(banner, BoxLayout.Y_AXIS));
		banner.setBackground(PRIMARY_COLOR);
		banner.setBorder(new EmptyBorder(25, 20, 20, 20));

		JLabel welcomeTitle = new JLabel("Welcome to SonarConnect!");
		welcomeTitle.setFont(new Font("Roboto", Font.BOLD, 28));
		welcomeTitle.setForeground(Color.WHITE);
		welcomeTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

		JLabel subtitle = new JLabel("Sign in or create a new account");
		subtitle.setFont(new Font("Roboto", Font.PLAIN, 24));
		subtitle.setForeground(new Color(220, 230, 250));
		subtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

		//swap between the login and signup pages
		JPanel swap = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
		swap.setOpaque(false);
		swap.setBorder(new EmptyBorder(18, 0, 0, 0));

		navLoginBtn = createBannerToggleButton("Login");
		navSignupBtn = createBannerToggleButton("Create Account");

		navLoginBtn.addActionListener(listener);
		navLoginBtn.setActionCommand("LOGIN");
		navSignupBtn.addActionListener(listener);
		navSignupBtn.setActionCommand("SIGNUP");

		swap.add(navLoginBtn);
		swap.add(navSignupBtn);

		banner.add(welcomeTitle);
		banner.add(Box.createVerticalStrut(5));
		banner.add(subtitle);
		banner.add(swap);

		return banner;
	}

	//creates the login panel
	private JPanel loginPanel() {
		JPanel wrapper = createCardWrapper();
		JPanel form = new JPanel(new GridBagLayout());
		form.setBackground(CARD_BG);
		GridBagConstraints gbc = createGbc();

		loginUsernameField = createStyledTextField();
		loginPasswordField = createStyledPasswordField();
		
		statusLabel = new JLabel(" ");
		statusLabel.setFont(new Font("Roboto", Font.BOLD, 20));

		submitBtn = createPrimaryButton("Sign In");
		submitBtn.addActionListener(listener);
		submitBtn.setActionCommand("SUBMIT_LOGIN");
		addFormRow(form, gbc, 0, "Username", loginUsernameField);
		addFormRow(form, gbc, 2, "Password", loginPasswordField);

		gbc.gridy = 4;
		gbc.insets = new Insets(15, 0, 5, 0);
		form.add(submitBtn, gbc);

		gbc.gridy = 5;
		gbc.insets = new Insets(8, 0, 0, 0);
		form.add(statusLabel, gbc);

		wrapper.add(form, BorderLayout.NORTH);
		return wrapper;
	}

	//new user panel
	private JPanel newUserPanel() {
		JPanel wrapper = createCardWrapper();
		JPanel form = new JPanel(new GridBagLayout());
		form.setBackground(CARD_BG);
		GridBagConstraints gbc = createGbc();

		fNameField = createStyledTextField();
		lNameField = createStyledTextField();
		signupPasswordField = createStyledPasswordField();

		//this will display the generated username from the user's first and last name
		label = new JLabel("Your username will appear here");
		label.setFont(new Font("Roboto", Font.BOLD, 24));
		label.setForeground(PRIMARY_COLOR);
		label.setHorizontalAlignment(SwingConstants.LEFT);

		passFeedback = new JTextArea();
		passFeedback.setEditable(false);
		passFeedback.setFont(new Font("Roboto", Font.PLAIN, 20));
		passFeedback.setForeground(Color.RED);

		createBtn = createPrimaryButton("Register");
		createBtn.addActionListener(listener);
		createBtn.setActionCommand("SUBMIT_SIGNUP");
		addFormRow(form, gbc, 0, "First Name", fNameField);
		addFormRow(form, gbc, 2, "Last Name", lNameField);
		addFormRow(form, gbc, 4, "Create Password", signupPasswordField);

		gbc.gridy = 6;
		gbc.insets = new Insets(15, 0, 5, 0);
		form.add(createBtn, gbc);

		gbc.gridy = 7;
		gbc.insets = new Insets(10, 0, 0, 0);
		form.add(label, gbc);

		gbc.gridy = 8;
		gbc.insets = new Insets(12, 0, 0, 0);
		form.add(passFeedback, gbc);

		wrapper.add(form, BorderLayout.NORTH);
		return wrapper;
	}


	//swaps the active cardlayout panel and updates banner button states
	void switchView(String viewName) {
		cardLayout.show(mainContentPanel, viewName);

		// Nimai: Makes Enter submit the active login or signup form.
		getRootPane().setDefaultButton("LOGIN".equals(viewName) ? submitBtn : createBtn);

		if (viewName.equals("LOGIN")) {
			navLoginBtn.setBackground(Color.WHITE);
			navLoginBtn.setForeground(PRIMARY_COLOR);
			navSignupBtn.setBackground(PRIMARY_DARK);
			navSignupBtn.setForeground(Color.WHITE);
		} else {
			navSignupBtn.setBackground(Color.WHITE);
			navSignupBtn.setForeground(PRIMARY_COLOR);
			navLoginBtn.setBackground(PRIMARY_DARK);
			navLoginBtn.setForeground(Color.WHITE);
		}
	}

	//styling helpers
	private JButton createBannerToggleButton(String text) {
		JButton btn = new JButton(text);
		btn.setFont(new Font("Roboto", Font.BOLD, 20));
		btn.setFocusPainted(false);
		btn.setBorderPainted(false);
		btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
		btn.setPreferredSize(new Dimension(175, 34));
		return btn;
	}

	private JButton createPrimaryButton(String text) {
		JButton btn = new JButton(text);
		btn.setFont(new Font("Roboto", Font.BOLD, 20));
		btn.setBackground(PRIMARY_COLOR);
		btn.setForeground(Color.WHITE);
		btn.setFocusPainted(false);
		btn.setBorderPainted(false);
		btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
		btn.setPreferredSize(new Dimension(280, 40));
		return btn;
	}

	private JTextField createStyledTextField() {
		JTextField field = new JTextField(20);
		field.setFont(new Font("Roboto", Font.PLAIN, 20));
		field.setPreferredSize(new Dimension(280, 50));
		field.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(new Color(206, 212, 218)),
				new EmptyBorder(4, 10, 4, 10)));
		return field;
	}

	private JPasswordField createStyledPasswordField() {
		JPasswordField field = new JPasswordField(20);
		field.setFont(new Font("Roboto", Font.PLAIN, 20));
		field.setPreferredSize(new Dimension(280, 50));
		field.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(new Color(206, 212, 218)),
				new EmptyBorder(4, 10, 4, 10)
				));
		return field;
	}
	private JPanel createCardWrapper() {
		JPanel outer = new JPanel(new BorderLayout());
		outer.setBackground(BG_COLOR);
		outer.setBorder(new EmptyBorder(20, 35, 25, 35));
		JPanel card = new JPanel(new BorderLayout());
		card.setBackground(CARD_BG);
		card.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(new Color(225, 230, 235)),
				new EmptyBorder(20, 25, 25, 25)
				));
		outer.add(card, BorderLayout.CENTER);
		return card;
	}
	private GridBagConstraints createGbc() {
		GridBagConstraints gbc = new GridBagConstraints();
		gbc.gridx = 0;
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.weightx = 1.0;
		return gbc;
	}
	private void addFormRow(JPanel panel, GridBagConstraints gbc, int row, String labelText, JComponent field) {
		JLabel label = new JLabel(labelText);
		label.setFont(new Font("Segoe UI", Font.BOLD, 12));
		label.setForeground(TEXT_DARK);
		gbc.gridy = row;
		gbc.insets = new Insets(8, 0, 4, 0);
		panel.add(label, gbc);
		gbc.gridy = row + 1;
		gbc.insets = new Insets(0, 0, 6, 0);
		panel.add(field, gbc);
	}
}
