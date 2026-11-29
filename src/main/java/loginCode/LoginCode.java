package loginCode;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
/*things to add:
 * + new account creation and storage
 * + prompt user to relogin after account creation
 * + login 
 * 		- tell the user their username (if their username doesn't exist, prompt them to make a new account)
 * 		- the the user their password is incorrect (if the username exists)
 * +  append a number to a user's name if their username already exists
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

	//hashmap used to store usernames (key) and passwords (val)
	public static HashMap<String, String> storage = new HashMap<String, String>();
	
	public static String setUsername(String fname, String lname) {
		//takes the user's first and last name to create a username
		char first = fname.charAt(0);
		String temp = first + lname;
		if(temp.length() > 16) {
			user = temp.substring(0,14);
		} else {
			user = temp;
		}
		//if the username already exists, append a number to the username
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

	//the method will return a list of criteria the password didn't meet
	//the list will be empty if the passwords meets all criteria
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
	}
	
	public static boolean login(String user, String password) {
		if(storage.containsKey(user) && storage.get(user).equals(password)) {
			return true;
		} else {
			return false;
		}
	}
}
