package fr.keo.tv;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Fonctions pures de nettoyage et normalisation des titres VOD/Séries
 * (suppression des préfixes langue/qualité, accents, chiffres romains, extraction d'année).
 */
final class KeoTitleNormalizer {

    private static final Pattern PAT_LEAD_PIPES = Pattern.compile("^(\\|[^|]{1,18})+\\|\\s*");
    private static final Pattern PAT_LEAD_BRACKETS = Pattern.compile("^(\\[[^\\]]{1,18}\\]\\s*)+");
    private static final Pattern PAT_LEAD_PARENS = Pattern.compile("^(\\([^\\)]{1,12}\\)\\s*)+");
    private static final Pattern PAT_LEAD_LANG_TAG = Pattern.compile("(?i)^(FR|VF|VFF|VFQ|VO|VOSTFR|VOST|MULTI|TRUEFRENCH|EN|AR|ES|DE|IT|PT|NL|TR|RU|4K|UHD|FHD|HD|SD|HEVC)\\s*[:\\-|]+\\s*");
    private static final Pattern PAT_LEAD_SHORT_CODE = Pattern.compile("^[A-Za-z]{2,4}\\s*[:\\-|]\\s+");
    private static final Pattern PAT_TRAIL_BRACKET_TAG = Pattern.compile("(?i)\\s*\\[(VF|VFF|VFQ|VO|VOSTFR|VOST|TRUEFRENCH|MULTI|EN|FR|4K|UHD|FHD|HD|SD|HEVC|1080P|720P)\\]");
    private static final Pattern PAT_TRAIL_PAREN_TAG = Pattern.compile("(?i)\\s*\\((VF|VFF|VFQ|VO|VOSTFR|VOST|TRUEFRENCH|MULTI|EN|FR|4K|UHD|FHD|HD|SD|HEVC|1080P|720P)\\)");
    private static final Pattern PAT_TRAIL_PIPE_TAG = Pattern.compile("(?i)\\s*\\|(VF|VFF|VFQ|VO|VOSTFR|VOST|TRUEFRENCH|MULTI|EN|FR|4K|UHD|FHD|HD|SD|HEVC|1080P|720P)\\|?");
    private static final Pattern PAT_PAREN_YEAR = Pattern.compile("\\s*\\((19|20)\\d{2}\\)");
    private static final Pattern PAT_BRACKET_YEAR = Pattern.compile("\\s*\\[(19|20)\\d{2}\\]");
    private static final Pattern PAT_TRAIL_YEAR = Pattern.compile("(?i)\\s+[-|]?\\s*(19|20)\\d{2}\\s*$");
    private static final Pattern PAT_QUAL_WORDS = Pattern.compile("(?i)\\s*\\b(VOSTFR|TRUEFRENCH|MULTI|4K|UHD|FHD|HD|HEVC|1080p|720p)\\b");
    private static final Pattern PAT_TRAIL_LANG = Pattern.compile("(?i)\\s+[-|]\\s*(VF|VFF|VFQ|VO|VOST|FR|EN)\\s*$");
    private static final Pattern PAT_PUNCT_TO_SPACE = Pattern.compile("['’‘`´:\\-–—/.,!?\"()\\[\\]]+");
    private static final Pattern PAT_ROMAN_II = Pattern.compile("\\bii\\b");
    private static final Pattern PAT_ROMAN_III = Pattern.compile("\\biii\\b");
    private static final Pattern PAT_ROMAN_IV = Pattern.compile("\\biv\\b");
    private static final Pattern PAT_ROMAN_V = Pattern.compile("\\bv\\b");
    private static final Pattern PAT_ROMAN_VI = Pattern.compile("\\bvi\\b");
    private static final Pattern PAT_ROMAN_VII = Pattern.compile("\\bvii\\b");
    private static final Pattern PAT_ROMAN_VIII = Pattern.compile("\\bviii\\b");
    private static final Pattern PAT_MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern PAT_DIA = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    static final Pattern PAT_SUBTITLE_SPLIT = Pattern.compile("\\s*:\\s*|\\s+[\\-–—]\\s+");
    private static final Pattern PAT_EXTRACT_YEAR_PAREN = Pattern.compile("[(\\[](19[2-9]\\d|20[0-3]\\d)[)\\]]");
    private static final Pattern PAT_EXTRACT_YEAR_ANY = Pattern.compile("\\b(19[2-9]\\d|20[0-3]\\d)\\b");

    static final Set<String> GENERIC_FRANCHISE_STOPWORDS = new HashSet<>(
            Arrays.asList(
                    "amour", "monde", "secret", "histoire", "famille", "police", "maison", "femme",
                    "homme", "enfant", "ombre", "retour", "dernier", "derniere", "aventure", "voyage",
                    "affaire", "crime", "guerre", "destin", "vengeance", "justice", "verite", "silence",
                    "paradise", "friends", "alive", "dreams", "robots", "insomnia", "boulevard"
            )
    );

    private KeoTitleNormalizer() {}

    private static int parseFourDigitYear(String s, int offset) {
        char c0 = s.charAt(offset);
        if (c0 != '1' && c0 != '2') return 0;
        char c1 = s.charAt(offset + 1);
        if (c1 < '0' || c1 > '9') return 0;
        char c2 = s.charAt(offset + 2);
        if (c2 < '0' || c2 > '9') return 0;
        char c3 = s.charAt(offset + 3);
        if (c3 < '0' || c3 > '9') return 0;
        return (c0 - '0') * 1000 + (c1 - '0') * 100 + (c2 - '0') * 10 + (c3 - '0');
    }

    static int extractYear(String rawName, String releaseDate) {
        if (rawName != null) {
            int len = rawName.length();
            for (int i = len - 6; i >= 0; i--) {
                char open = rawName.charAt(i);
                char close = rawName.charAt(i + 5);
                if ((open == '(' && close == ')') || (open == '[' && close == ']')) {
                    int y = parseFourDigitYear(rawName, i + 1);
                    if (y >= 1920 && y <= 2039) return y;
                }
            }
        }
        if (releaseDate != null) {
            int len = releaseDate.length();
            for (int i = 0; i <= len - 4; i++) {
                int y = parseFourDigitYear(releaseDate, i);
                if (y >= 1920 && y <= 2039) {
                    boolean startOk = (i == 0) || !Character.isDigit(releaseDate.charAt(i - 1));
                    boolean endOk = (i + 4 >= len) || !Character.isDigit(releaseDate.charAt(i + 4));
                    if (startOk && endOk) return y;
                }
            }
        }
        return 0;
    }

    static String[] splitSubtitleFast(String cleanTitle) {
        if (cleanTitle == null) return null;
        int len = cleanTitle.length();
        if (len < 5) return null;
        int colonIdx = cleanTitle.indexOf(':');
        int splitStart = -1;
        int splitEnd = -1;
        if (colonIdx > 0 && colonIdx < len - 1) {
            splitStart = colonIdx;
            splitEnd = colonIdx + 1;
        } else {
            for (int i = 1; i < len - 2; i++) {
                char c = cleanTitle.charAt(i);
                if ((c == '-' || c == '–' || c == '—')
                        && cleanTitle.charAt(i - 1) == ' '
                        && cleanTitle.charAt(i + 1) == ' ') {
                    splitStart = i - 1;
                    splitEnd = i + 2;
                    break;
                }
            }
        }
        if (splitStart <= 0) return null;
        String b = cleanTitle.substring(0, splitStart).trim();
        String s = cleanTitle.substring(splitEnd).trim();
        if (b.isEmpty() || s.isEmpty()) return null;
        return new String[]{b, s};
    }

    static boolean hasPreferredLangTagFast(String raw) {
        if (raw == null) return false;
        int limit = Math.min(raw.length(), 28);
        for (int i = 0; i < limit - 1; i++) {
            char c0 = raw.charAt(i);
            char c1 = raw.charAt(i + 1);
            if ((c0 == 'F' || c0 == 'f') && (c1 == 'R' || c1 == 'r')) return true;
            if ((c0 == 'V' || c0 == 'v') && (c1 == 'F' || c1 == 'f' || c1 == 'O' || c1 == 'o')) return true;
            if ((c0 == 'M' || c0 == 'm') && (c1 == 'U' || c1 == 'u')) return true;
        }
        return false;
    }

    static String stripAccentsLowerFast(String s) {
        if (s == null || s.isEmpty()) return "";
        int len = s.length();
        boolean needsChange = false;
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            if (ch >= 128 || (ch >= 'A' && ch <= 'Z')) {
                needsChange = true;
                break;
            }
        }
        if (!needsChange) return s;

        StringBuilder sb = new StringBuilder(len + 4);
        boolean needsNfd = false;
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            if (ch < 128) {
                if (ch >= 'A' && ch <= 'Z') {
                    sb.append((char) (ch + 32));
                } else {
                    sb.append(ch);
                }
            } else {
                switch (ch) {
                    case '\u00A0': case '\u202F': case '\u2007': case '\u2060':
                        sb.append(' '); break;
                    case 'à': case 'â': case 'ä': case 'á': case 'ã': case 'å':
                    case 'À': case 'Â': case 'Ä': case 'Á': case 'Ã': case 'Å':
                        sb.append('a'); break;
                    case 'é': case 'è': case 'ê': case 'ë':
                    case 'É': case 'È': case 'Ê': case 'Ë':
                        sb.append('e'); break;
                    case 'î': case 'ï': case 'í': case 'ì':
                    case 'Î': case 'Ï': case 'Í': case 'Ì':
                        sb.append('i'); break;
                    case 'ô': case 'ö': case 'ó': case 'ò': case 'õ':
                    case 'Ô': case 'Ö': case 'Ó': case 'Ò': case 'Õ':
                        sb.append('o'); break;
                    case 'ù': case 'û': case 'ü': case 'ú':
                    case 'Ù': case 'Û': case 'Ü': case 'Ú':
                        sb.append('u'); break;
                    case 'ç': case 'Ç':
                        sb.append('c'); break;
                    case 'ñ': case 'Ñ':
                        sb.append('n'); break;
                    case 'ÿ': case 'ý': case 'Ÿ': case 'Ý':
                        sb.append('y'); break;
                    case 'œ': case 'Œ':
                        sb.append("oe"); break;
                    case 'æ': case 'Æ':
                        sb.append("ae"); break;
                    case '’': case '‘': case '´':
                        sb.append('\''); break;
                    case '–': case '—':
                        sb.append('-'); break;
                    default:
                        sb.append(Character.toLowerCase(ch));
                        needsNfd = true;
                        break;
                }
            }
        }
        String res = sb.toString();
        if (needsNfd) {
            String normalized = Normalizer.normalize(res, Normalizer.Form.NFD);
            res = PAT_DIA.matcher(normalized).replaceAll("");
        }
        return res;
    }

    static String stripAccents(String s) {
        if (s == null || s.isEmpty()) return "";
        int len = s.length();
        boolean hasSpecial = false;
        for (int i = 0; i < len; i++) {
            if (s.charAt(i) >= 128) {
                hasSpecial = true;
                break;
            }
        }
        if (!hasSpecial) return s;

        StringBuilder sb = new StringBuilder(len + 4);
        boolean needsNfd = false;
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            if (ch < 128) {
                sb.append(ch);
            } else {
                switch (ch) {
                    case '\u00A0':
                    case '\u202F':
                    case '\u2007':
                    case '\u2060':
                        sb.append(' ');
                        break;
                    case 'à': case 'â': case 'ä': case 'á': case 'ã': case 'å':
                        sb.append('a'); break;
                    case 'À': case 'Â': case 'Ä': case 'Á': case 'Ã': case 'Å':
                        sb.append('A'); break;
                    case 'é': case 'è': case 'ê': case 'ë':
                        sb.append('e'); break;
                    case 'É': case 'È': case 'Ê': case 'Ë':
                        sb.append('E'); break;
                    case 'î': case 'ï': case 'í': case 'ì':
                        sb.append('i'); break;
                    case 'Î': case 'Ï': case 'Í': case 'Ì':
                        sb.append('I'); break;
                    case 'ô': case 'ö': case 'ó': case 'ò': case 'õ':
                        sb.append('o'); break;
                    case 'Ô': case 'Ö': case 'Ó': case 'Ò': case 'Õ':
                        sb.append('O'); break;
                    case 'ù': case 'û': case 'ü': case 'ú':
                        sb.append('u'); break;
                    case 'Ù': case 'Û': case 'Ü': case 'Ú':
                        sb.append('U'); break;
                    case 'ç':
                        sb.append('c'); break;
                    case 'Ç':
                        sb.append('C'); break;
                    case 'ñ':
                        sb.append('n'); break;
                    case 'Ñ':
                        sb.append('N'); break;
                    case 'ÿ': case 'ý':
                        sb.append('y'); break;
                    case 'Ÿ': case 'Ý':
                        sb.append('Y'); break;
                    case 'œ':
                        sb.append("oe"); break;
                    case 'Œ':
                        sb.append("OE"); break;
                    case 'æ':
                        sb.append("ae"); break;
                    case 'Æ':
                        sb.append("AE"); break;
                    case '’': case '‘': case '´':
                        sb.append('\''); break;
                    case '–': case '—':
                        sb.append('-'); break;
                    default:
                        sb.append(ch);
                        needsNfd = true;
                        break;
                }
            }
        }
        String res = sb.toString();
        if (needsNfd) {
            String normalized = Normalizer.normalize(res, Normalizer.Form.NFD);
            res = PAT_DIA.matcher(normalized).replaceAll("");
        }
        return res;
    }

    static String extractCleanTitle(String rawName) {
        if (rawName == null || rawName.isEmpty()) return "";
        String s = rawName;
        if (s.indexOf('\u00A0') >= 0 || s.indexOf('\u202F') >= 0 || s.indexOf('\u2007') >= 0) {
            s = s.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2007', ' ');
        }
        int len = s.length();
        int start = 0;
        while (start < len && s.charAt(start) <= ' ') start++;

        // Fast-path: strip leading |...| tags (e.g. "|FR|", "|VO|STFR|") without regex
        while (start < len && s.charAt(start) == '|') {
            int nextPipe = s.indexOf('|', start + 1);
            if (nextPipe > start && nextPipe - start <= 20) {
                start = nextPipe + 1;
                while (start < len && (s.charAt(start) == '|' || s.charAt(start) <= ' ')) {
                    if (s.charAt(start) == '|') {
                        int np2 = s.indexOf('|', start + 1);
                        if (np2 > start && np2 - start <= 20) {
                            start = np2 + 1;
                        } else {
                            start++;
                            break;
                        }
                    } else {
                        start++;
                    }
                }
            } else {
                break;
            }
        }

        // Fast-path: strip leading [...] tags without regex
        while (start < len && s.charAt(start) == '[') {
            int nextBracket = s.indexOf(']', start + 1);
            if (nextBracket > start && nextBracket - start <= 20) {
                start = nextBracket + 1;
                while (start < len && s.charAt(start) <= ' ') start++;
            } else {
                break;
            }
        }

        // Fast-path: strip leading (...) tags without regex
        while (start < len && s.charAt(start) == '(') {
            int nextParen = s.indexOf(')', start + 1);
            if (nextParen > start && nextParen - start <= 14) {
                start = nextParen + 1;
                while (start < len && s.charAt(start) <= ' ') start++;
            } else {
                break;
            }
        }

        int end = len;
        while (end > start && s.charAt(end - 1) <= ' ') end--;

        // Fast-path: strip trailing (YYYY) or [YYYY] without regex
        while (end - start >= 6) {
            char close = s.charAt(end - 1);
            char open = s.charAt(end - 6);
            if ((open == '(' && close == ')') || (open == '[' && close == ']')) {
                int y = parseFourDigitYear(s, end - 5);
                if (y >= 1900 && y <= 2099) {
                    end -= 6;
                    while (end > start && s.charAt(end - 1) <= ' ') end--;
                    continue;
                }
            }
            break;
        }

        if (start > 0 || end < len) {
            s = s.substring(start, end);
        }

        // Only invoke leading code regexes if a ':', '-', or '|' exists near the start
        int checkLeadLimit = Math.min(s.length(), 14);
        boolean hasLeadSep = false;
        for (int i = 1; i < checkLeadLimit; i++) {
            char c = s.charAt(i);
            if (c == ':' || c == '-' || c == '|') {
                hasLeadSep = true;
                break;
            }
        }
        if (hasLeadSep) {
            s = PAT_LEAD_LANG_TAG.matcher(s).replaceFirst("");
            s = PAT_LEAD_SHORT_CODE.matcher(s).replaceFirst("");
        }

        if (s.indexOf('[') >= 0) {
            s = PAT_TRAIL_BRACKET_TAG.matcher(s).replaceAll("");
            s = PAT_BRACKET_YEAR.matcher(s).replaceAll("");
        }
        if (s.indexOf('(') >= 0) {
            s = PAT_TRAIL_PAREN_TAG.matcher(s).replaceAll("");
            s = PAT_PAREN_YEAR.matcher(s).replaceAll("");
        }
        if (s.indexOf('|') >= 0) {
            s = PAT_TRAIL_PIPE_TAG.matcher(s).replaceAll("");
        }
        if (s.length() >= 5) {
            char lastCh = s.charAt(s.length() - 1);
            if (lastCh >= '0' && lastCh <= '9') {
                s = PAT_TRAIL_YEAR.matcher(s).replaceAll("");
            }
            if (s.indexOf('-') >= 0 || s.indexOf('|') >= 0) {
                s = PAT_TRAIL_LANG.matcher(s).replaceAll("");
            }
        }
        return s.trim();
    }

    static String normalizeCleanedTitle(String cleaned) {
        if (cleaned == null || cleaned.isEmpty()) return "";
        int len = cleaned.length();
        StringBuilder sb = new StringBuilder(len + 6);
        boolean lastWasSpace = true;
        boolean hasIorV = false;
        boolean needsNfd = false;

        for (int i = 0; i < len; i++) {
            char ch = cleaned.charAt(i);
            char mapped = 0;
            if (ch < 128) {
                if (ch >= 'a' && ch <= 'z') {
                    mapped = ch;
                } else if (ch >= 'A' && ch <= 'Z') {
                    mapped = (char) (ch + 32);
                } else if (ch >= '0' && ch <= '9') {
                    mapped = ch;
                } else if (ch == '&') {
                    if (!lastWasSpace) sb.append(' ');
                    sb.append("et ");
                    lastWasSpace = true;
                    continue;
                } else {
                    if (!lastWasSpace) {
                        sb.append(' ');
                        lastWasSpace = true;
                    }
                    continue;
                }
            } else {
                switch (ch) {
                    case 'à': case 'â': case 'ä': case 'á': case 'ã': case 'å':
                    case 'À': case 'Â': case 'Ä': case 'Á': case 'Ã': case 'Å':
                        mapped = 'a'; break;
                    case 'é': case 'è': case 'ê': case 'ë':
                    case 'É': case 'È': case 'Ê': case 'Ë':
                        mapped = 'e'; break;
                    case 'î': case 'ï': case 'í': case 'ì':
                    case 'Î': case 'Ï': case 'Í': case 'Ì':
                        mapped = 'i'; break;
                    case 'ô': case 'ö': case 'ó': case 'ò': case 'õ':
                    case 'Ô': case 'Ö': case 'Ó': case 'Ò': case 'Õ':
                        mapped = 'o'; break;
                    case 'ù': case 'û': case 'ü': case 'ú':
                    case 'Ù': case 'Û': case 'Ü': case 'Ú':
                        mapped = 'u'; break;
                    case 'ç': case 'Ç':
                        mapped = 'c'; break;
                    case 'ñ': case 'Ñ':
                        mapped = 'n'; break;
                    case 'ÿ': case 'ý': case 'Ÿ': case 'Ý':
                        mapped = 'y'; break;
                    case 'œ': case 'Œ':
                        sb.append("oe");
                        lastWasSpace = false;
                        continue;
                    case 'æ': case 'Æ':
                        sb.append("ae");
                        lastWasSpace = false;
                        continue;
                    case '\u00A0': case '\u202F': case '\u2007': case '\u2060':
                    case '’': case '‘': case '´': case '–': case '—':
                        if (!lastWasSpace) {
                            sb.append(' ');
                            lastWasSpace = true;
                        }
                        continue;
                    default:
                        if (Character.isLetterOrDigit(ch)) {
                            mapped = Character.toLowerCase(ch);
                            needsNfd = true;
                        } else {
                            if (!lastWasSpace) {
                                sb.append(' ');
                                lastWasSpace = true;
                            }
                            continue;
                        }
                        break;
                }
            }
            if (mapped == 'i' || mapped == 'v') hasIorV = true;
            sb.append(mapped);
            lastWasSpace = false;
        }

        if (lastWasSpace && sb.length() > 0) {
            sb.setLength(sb.length() - 1);
        }
        String s = sb.toString();
        if (needsNfd) {
            String normalized = Normalizer.normalize(s, Normalizer.Form.NFD);
            s = PAT_DIA.matcher(normalized).replaceAll("");
        }
        if (hasIorV) {
            s = replaceStandaloneRomanNumeralsFast(s);
        }
        return s;
    }

    private static String replaceStandaloneRomanNumeralsFast(String s) {
        int len = s.length();
        if (len == 0) return s;
        StringBuilder out = null;
        int lastCopied = 0;
        int i = 0;
        while (i < len) {
            int wordStart = i;
            while (i < len && s.charAt(i) != ' ') i++;
            int wLen = i - wordStart;
            if (wLen >= 1 && wLen <= 4) {
                char c0 = s.charAt(wordStart);
                if (c0 == 'i' || c0 == 'v') {
                    char rep = 0;
                    if (wLen == 1 && c0 == 'v') {
                        rep = '5';
                    } else if (wLen == 2) {
                        char c1 = s.charAt(wordStart + 1);
                        if (c0 == 'i' && c1 == 'i') rep = '2';
                        else if (c0 == 'i' && c1 == 'v') rep = '4';
                        else if (c0 == 'v' && c1 == 'i') rep = '6';
                    } else if (wLen == 3) {
                        char c1 = s.charAt(wordStart + 1);
                        char c2 = s.charAt(wordStart + 2);
                        if (c0 == 'i' && c1 == 'i' && c2 == 'i') rep = '3';
                        else if (c0 == 'v' && c1 == 'i' && c2 == 'i') rep = '7';
                    } else if (wLen == 4) {
                        if (c0 == 'v' && s.charAt(wordStart + 1) == 'i' && s.charAt(wordStart + 2) == 'i' && s.charAt(wordStart + 3) == 'i') {
                            rep = '8';
                        }
                    }
                    if (rep != 0) {
                        if (out == null) out = new StringBuilder(len);
                        out.append(s, lastCopied, wordStart);
                        out.append(rep);
                        lastCopied = i;
                    }
                }
            }
            i++; // skip space
        }
        if (out == null) return s;
        if (lastCopied < len) out.append(s, lastCopied, len);
        return out.toString();
    }

    static String normalizeTitleForMatch(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return normalizeCleanedTitle(extractCleanTitle(raw));
    }

    static String stripLeadingArticle(String norm) {
        if (norm == null || norm.isEmpty()) return "";
        String rem = norm;
        if (norm.startsWith("les ") || norm.startsWith("the ") || norm.startsWith("des ") || norm.startsWith("une ")) {
            rem = norm.substring(4).trim();
        } else if (norm.startsWith("le ") || norm.startsWith("la ") || norm.startsWith("un ")) {
            rem = norm.substring(3).trim();
        } else if (norm.startsWith("l ") || norm.startsWith("d ")) {
            rem = norm.substring(2).trim();
        }
        if (rem.length() < 6 || GENERIC_FRANCHISE_STOPWORDS.contains(rem)) {
            return norm;
        }
        return rem;
    }

    static boolean containsWholeWordOrPrefix(String textNorm, String word, boolean requireWholeWord) {
        if (textNorm == null || textNorm.isEmpty() || word == null || word.isEmpty()) return false;
        int idx = 0;
        int wLen = word.length();
        int tLen = textNorm.length();
        while ((idx = textNorm.indexOf(word, idx)) >= 0) {
            boolean startOk = (idx == 0) || !Character.isLetterOrDigit(textNorm.charAt(idx - 1));
            if (startOk) {
                int endIdx = idx + wLen;
                if (!requireWholeWord) return true;
                boolean endOk = (endIdx >= tLen) || !Character.isLetterOrDigit(textNorm.charAt(endIdx));
                if (endOk) return true;
            }
            idx += 1;
        }
        return false;
    }

    static boolean containsAllWordsInMetadata(String metaNorm, String[] words) {
        if (metaNorm == null || metaNorm.isEmpty() || words == null || words.length == 0) return false;
        for (String w : words) {
            if (w.isEmpty()) continue;
            // Require whole word match when multi-word or < 6 chars so "Robin" never matches "Robinson"
            boolean requireWhole = (words.length > 1) || (w.length() < 6);
            if (!containsWholeWordOrPrefix(metaNorm, w, requireWhole)) {
                return false;
            }
        }
        return true;
    }

    static boolean containsAllWholeWords(String metaNorm, String[] words) {
        if (metaNorm == null || metaNorm.isEmpty() || words == null || words.length == 0) return false;
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (!containsWholeWordOrPrefix(metaNorm, w, true)) {
                return false;
            }
        }
        return true;
    }

    static String stripTrailingSingleDigit(String s) {
        if (s == null) return "";
        int len = s.length();
        if (len >= 3 && s.charAt(len - 2) == ' ') {
            char last = s.charAt(len - 1);
            if (last >= '1' && last <= '9') {
                return s.substring(0, len - 2).trim();
            }
        }
        return s;
    }

    private static void addYearToKey(Map<String, Set<Integer>> map, String key, int year) {
        if (map == null || key == null || key.isEmpty() || year <= 0) return;
        Set<Integer> set = map.get(key);
        if (set == null) {
            set = new HashSet<>(4);
            map.put(key, set);
        }
        set.add(year);
    }

    static void registerTitleYear(Map<String, Set<Integer>> map, String rawTitle, int year) {
        if (map == null || rawTitle == null || year <= 0) return;
        String cleaned = extractCleanTitle(rawTitle);
        if (cleaned.length() < 2) return;
        String normFull = normalizeCleanedTitle(cleaned);
        if (normFull.length() < 2) return;

        addYearToKey(map, normFull, year);
        addYearToKey(map, normFull + " 1", year);
        String rootFull = stripTrailingSingleDigit(normFull);
        if (rootFull.length() >= 4) {
            addYearToKey(map, rootFull, year);
        }

        String noArt = stripLeadingArticle(normFull);
        if (noArt.length() >= 4 && !noArt.equals(normFull)) {
            addYearToKey(map, noArt, year);
            addYearToKey(map, noArt + " 1", year);
            String rootNoArt = stripTrailingSingleDigit(noArt);
            if (rootNoArt.length() >= 4) {
                addYearToKey(map, rootNoArt, year);
            }
        }

        String[] parts = splitSubtitleFast(cleaned);
        if (parts != null) {
            String normBase = normalizeCleanedTitle(parts[0]);
            String normSub = normalizeCleanedTitle(parts[1]);
            if (normBase.length() >= 4) {
                addYearToKey(map, normBase, year);
                addYearToKey(map, normBase + " 1", year);
                String baseRoot = stripTrailingSingleDigit(normBase);
                if (baseRoot.length() >= 4) {
                    addYearToKey(map, baseRoot, year);
                    if (normSub.length() >= 4) {
                        addYearToKey(map, baseRoot + " " + normSub, year);
                    }
                }
                String baseNoArt = stripLeadingArticle(normBase);
                if (baseNoArt.length() >= 4) {
                    addYearToKey(map, baseNoArt, year);
                    addYearToKey(map, baseNoArt + " 1", year);
                    String baseNoArtRoot = stripTrailingSingleDigit(baseNoArt);
                    if (baseNoArtRoot.length() >= 4) {
                        addYearToKey(map, baseNoArtRoot, year);
                    }
                }
            }
        }
    }

    static boolean isAllDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    static void incrementRootCount(Map<String, Integer> rootCounts, String candidateRoot, Set<String> seenRootsInSameTitle) {
        if (candidateRoot == null) return;
        String root = stripTrailingSingleDigit(candidateRoot);
        if (root.length() >= 5 && !isAllDigits(root) && !GENERIC_FRANCHISE_STOPWORDS.contains(root)) {
            if (seenRootsInSameTitle.add(root)) {
                Integer cur = rootCounts.get(root);
                rootCounts.put(root, cur == null ? 1 : (cur + 1));
            }
        }
    }
}
