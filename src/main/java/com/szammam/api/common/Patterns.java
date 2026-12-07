package com.szammam.api.common;

/** Validation regexes shared by several request bodies. */
public final class Patterns {

	public static final String NOT_BLANK = "(?s).*\\S.*";

	/** A UUID, or "" to remove the value. */
	public static final String UUID_OR_EMPTY = "^$|^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

	/** Text patterns that also accept "" (which removes the value). */
	public static final String TAX_ID = "^$|^[0-9]{10}$";

	public static final String IBAN = "^$|^[A-Z]{2}[0-9]{2}( ?[A-Z0-9]){11,30}$";

	public static final String WEB_URL = "^$|^https?://\\S+$";

	private Patterns() {
	}

}
