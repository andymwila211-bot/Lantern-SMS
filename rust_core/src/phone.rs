//! Phone number normalization (E.164 best-effort), matching, and sender classification.

/// Returns true if the address is a short code (3-6 digits) or contains alphabetic characters
/// (alphanumeric sender IDs like "BANKALERT" or "Amazon").
pub fn is_short_code_or_alphanumeric(raw: &str) -> bool {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return true;
    }

    let mut has_alpha = false;
    let mut digit_count = 0usize;

    for ch in trimmed.chars() {
        if ch.is_ascii_alphabetic() {
            has_alpha = true;
            break;
        }
        if ch.is_ascii_digit() {
            digit_count += 1;
        }
    }

    if has_alpha {
        return true;
    }

    // Standard short codes are typically 3 to 6 digits (occasionally up to 6 even with country prefix absent).
    digit_count > 0 && digit_count <= 6
}

/// Normalizes a phone number into E.164 format where possible using an ISO-2 default country code.
/// Handles `+` international prefixes, `00` IDD prefix, and common domestic leading-zero stripping.
pub fn normalize_e164(raw: &str, default_country: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    if is_short_code_or_alphanumeric(trimmed) {
        return trimmed.to_ascii_uppercase();
    }

    let starts_with_plus = trimmed.starts_with('+');
    let mut digits = String::with_capacity(trimmed.len());
    for ch in trimmed.chars() {
        if ch.is_ascii_digit() {
            digits.push(ch);
        }
    }

    if digits.is_empty() {
        return trimmed.to_string();
    }

    if starts_with_plus {
        return format!("+{}", digits);
    }

    if digits.starts_with("00") && digits.len() > 8 {
        return format!("+{}", &digits[2..]);
    }

    let cc = calling_code_for_iso(default_country);

    match default_country.to_ascii_uppercase().as_str() {
        "US" | "CA" => {
            if digits.len() == 10 {
                format!("+1{}", digits)
            } else if digits.len() == 11 && digits.starts_with('1') {
                format!("+{}", digits)
            } else if digits.len() >= 11 {
                format!("+{}", digits)
            } else {
                digits
            }
        }
        "GB" | "UK" => {
            if digits.starts_with('0') && (digits.len() == 10 || digits.len() == 11) {
                format!("+44{}", &digits[1..])
            } else if digits.starts_with("44") && digits.len() >= 11 {
                format!("+{}", digits)
            } else {
                format!("+44{}", digits)
            }
        }
        "ZM" => {
            if digits.starts_with('0') && digits.len() == 10 {
                format!("+260{}", &digits[1..])
            } else if digits.starts_with("260") && digits.len() >= 12 {
                format!("+{}", digits)
            } else if digits.len() == 9 {
                format!("+260{}", digits)
            } else {
                format!("+{}", digits)
            }
        }
        "ZA" => {
            if digits.starts_with('0') && digits.len() == 10 {
                format!("+27{}", &digits[1..])
            } else if digits.starts_with("27") && digits.len() >= 11 {
                format!("+{}", digits)
            } else {
                format!("+{}", digits)
            }
        }
        _ => {
            if let Some(code) = cc {
                if digits.starts_with('0') && digits.len() >= 9 {
                    format!("+{}{}", code, &digits[1..])
                } else if digits.starts_with(code) && digits.len() >= code.len() + 7 {
                    format!("+{}", digits)
                } else if digits.len() >= 11 {
                    format!("+{}", digits)
                } else {
                    format!("+{}{}", code, digits)
                }
            } else if digits.len() >= 11 {
                format!("+{}", digits)
            } else {
                digits
            }
        }
    }
}

/// Checks whether two phone numbers refer to the same subscriber, tolerating formatting differences
/// and national vs E.164 representation.
pub fn numbers_match(a: &str, b: &str, default_country: &str) -> bool {
    let na = normalize_e164(a, default_country);
    let nb = normalize_e164(b, default_country);
    if na.is_empty() || nb.is_empty() {
        return false;
    }
    if na == nb {
        return true;
    }
    if is_short_code_or_alphanumeric(&na) || is_short_code_or_alphanumeric(&nb) {
        return na.eq_ignore_ascii_case(&nb);
    }

    let da: String = na.chars().filter(|c| c.is_ascii_digit()).collect();
    let db: String = nb.chars().filter(|c| c.is_ascii_digit()).collect();

    if da.len() >= 9 && db.len() >= 9 {
        let tail_len = 9;
        return da[da.len() - tail_len..] == db[db.len() - tail_len..];
    }
    da == db
}

fn calling_code_for_iso(iso: &str) -> Option<&'static str> {
    match iso.to_ascii_uppercase().as_str() {
        "US" | "CA" => Some("1"),
        "GB" | "UK" => Some("44"),
        "DE" => Some("49"),
        "FR" => Some("33"),
        "ES" => Some("34"),
        "IT" => Some("39"),
        "NL" => Some("31"),
        "SE" => Some("46"),
        "NO" => Some("47"),
        "DK" => Some("45"),
        "PL" => Some("48"),
        "AU" => Some("61"),
        "NZ" => Some("64"),
        "IN" => Some("91"),
        "BR" => Some("55"),
        "MX" => Some("52"),
        "JP" => Some("81"),
        "KR" => Some("82"),
        "SG" => Some("65"),
        "ZA" => Some("27"),
        "ZM" => Some("260"),
        "KE" => Some("254"),
        "NG" => Some("234"),
        "GH" => Some("233"),
        "ZW" => Some("263"),
        "BW" => Some("267"),
        "TZ" => Some("255"),
        "UG" => Some("256"),
        "EG" => Some("20"),
        "AE" => Some("971"),
        "SA" => Some("966"),
        "IE" => Some("353"),
        "PT" => Some("351"),
        "CH" => Some("41"),
        "AT" => Some("43"),
        "BE" => Some("32"),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn detects_short_codes_and_alpha() {
        assert!(is_short_code_or_alphanumeric("12345"));
        assert!(is_short_code_or_alphanumeric("808"));
        assert!(is_short_code_or_alphanumeric("BANKALERT"));
        assert!(is_short_code_or_alphanumeric("MTN-Info"));
        assert!(!is_short_code_or_alphanumeric("+1 (555) 234-5678"));
        assert!(!is_short_code_or_alphanumeric("0971234567"));
    }

    #[test]
    fn normalizes_and_matches() {
        assert_eq!(normalize_e164("(555) 234-5678", "US"), "+15552345678");
        assert_eq!(normalize_e164("0044 7700 900123", "GB"), "+447700900123");
        assert_eq!(normalize_e164("0971 234 567", "ZM"), "+260971234567");
        assert!(numbers_match("0971234567", "+260 97 123 4567", "ZM"));
        assert!(numbers_match("555-234-5678", "+15552345678", "US"));
        assert!(!numbers_match("555-234-5678", "555-234-9999", "US"));
    }
}
