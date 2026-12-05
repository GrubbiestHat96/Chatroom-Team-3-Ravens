package loginCode;

import java.util.HashMap;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
/*things to add:
 * + new account creation and storage
 * + prompt user to relogin after account creation
 * + login 
 * 		- tell the user their username (if their username doesn't exist, prompt them to make a new account)
 * 		- the the user their password is incorrect (if the username exists)
 * x append a number to a user's name if their username already exists
 */
public class LoginCode {
	public static String user;
	public static String name;
	public static boolean valid;
	public static String passwrd;

	public static boolean  numbCheck;
	public static boolean  upperCheck;
	public static boolean  specialCheck;
	public static boolean  space;
	public static boolean  lengthCheck;
	public static int count = 1;


	public static HashMap<String, String> storage = new HashMap<String, String>();
	private static final String FILE_NAME = "user_storage";

	public static void loadUsers() {
		File file = new File(FILE_NAME);
		if(!file.exists()) {
			return;
		}

		try (BufferedReader reader = new BufferedReader(new FileReader(file))){
			String line;
			while((line = reader.readLine()) != null) {
				String[] parts = line.split(":", 2);
				if(parts.length == 2) {
					storage.put(parts[0], parts[1]);
				}
			}
		} catch (IOException e) {
			System.out.println("Error loading users: " + e.getMessage());
		}
	}
	
	public static void saveUsers() {
		try(BufferedWriter writer = new BufferedWriter(new FileWriter(FILE_NAME))){
			for(Map.Entry<String, String> entry : storage.entrySet()) {
				writer.write(entry.getKey() + ":" + entry.getValue());
				writer.newLine();
			}
		} catch (IOException e) {
			System.out.println("Error saving users: " + e.getMessage());
		}
	}
	public static String setUsername(String fname, String lname) {
		char first = fname.charAt(0);
		String temp = first + lname;
		if(temp.length() > 16) {
			user = temp.substring(0,14).toLowerCase();
		} else {
			user = temp.toLowerCase();
		}

		if(storage.containsKey(user)) {
			for(String u : storage.keySet()) {
				String[] result = u.split("\\d+");
				if(user.equals(result[0])) {
					count ++;
				}
			}
			user = user.concat(Integer.toString(count));
			count = 1;
		}
		return user;
	}

	public static List<String> checkPassword(String tempPassword) {
		List<String> reqs = new ArrayList<>();
		if(storage.get(user) == null) {
			valid = false;
		}
		
		//resets values back to false after every user login
		lengthCheck = false;
		numbCheck = false;
		upperCheck = false;
		specialCheck = false;
		space = false;

		//determines if the password is valid
		if(tempPassword.length() >= 8) {
			lengthCheck = true;
		}

		for(int i = 0; i < tempPassword.length(); i++) {
			char c = tempPassword.charAt(i);
			if(Character.isDigit(c)) {
				numbCheck = true;
			} else if (Character.isUpperCase(c)) {
				upperCheck = true;
			}else if (Character.isWhitespace(c)) {
				space = true;
			} else if (!Character.isLetterOrDigit(c)) { // can't have a space in a password
				 specialCheck = true;
			} else {

			}
		}

		//adds missing requirements to a list
			if(numbCheck == false) {
				reqs.add("A number");
			}

			if(upperCheck == false) {
				reqs.add("An uppercase letter");
			}

			if(specialCheck == false) {
				reqs.add("A special character, such as: !@#$%^&*()");
			}

			if(lengthCheck == false) {
				reqs.add("A length of at least 8 characters");
			}
		return reqs;
	}
	
	public static void addUser(String username, String password) {
		storage.put(username, password);
		saveUsers();
	}
	
	public static boolean login(String user, String password) {
		if(storage.containsKey(user) && storage.get(user).equals(password)) {
			return true;
		} else {
			return false;
		}
	}
}
