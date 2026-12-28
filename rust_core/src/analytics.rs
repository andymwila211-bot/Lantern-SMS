//! On-device ML / statistical messaging analytics & TF-IDF search engine in Rust.
//! Runs entirely locally with zero network calls and minimal memory for a 2 GB RAM tablet.

use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};

#[derive(Debug, Deserialize)]
pub struct MsgRecord {
    pub id: i64,
    pub thread_id: i64,
    pub address: String,
    pub display_name: String,
    pub body: String,
    pub timestamp_ms: i64,
    pub is_incoming: bool,
    pub is_read: bool,
    pub is_ai_reply: bool,
    pub is_allow_listed: bool,
}

#[derive(Debug, Serialize)]
pub struct SearchHit {
    pub id: i64,
    pub thread_id: i64,
    pub score: f64,
}

#[derive(Debug, Serialize)]
pub struct ContactInsight {
    pub address: String,
    pub display_name: String,
    pub incoming_count: usize,
    pub outgoing_count: usize,
    pub avg_response_minutes: f64,
    pub urgency_score: f64,
    pub sentiment_score: f64,
    pub neglect_risk: f64,
    pub recommend_allow_list: bool,
    pub recommendation_reason: String,
    pub suggested_delay_minutes: i32,
}

#[derive(Debug, Serialize)]
pub struct AnalyticsReport {
    pub total_messages: usize,
    pub total_incoming: usize,
    pub total_outgoing: usize,
    pub total_ai_replies: usize,
    pub unread_count: usize,
    pub median_reply_minutes: f64,
    pub peak_hour_of_day: u32,
    pub hourly_distribution: [usize; 24],
    pub top_keywords: Vec<String>,
    pub overall_sentiment: f64,
    pub recommended_global_delay_minutes: i32,
    pub contact_insights: Vec<ContactInsight>,
    pub actionable_recommendations: Vec<String>,
}

const STOP_WORDS: &[&str] = &[
    "the", "and", "for", "that", "this", "with", "you", "your", "have", "from", "are", "was",
    "were", "will", "would", "could", "should", "can", "not", "but", "what", "when", "where",
    "who", "how", "all", "any", "been", "just", "like", "about", "there", "their", "them",
    "then", "than", "into", "some", "more", "out", "now", "here", "hey", "hi", "hello", "yes",
    "yeah", "okay", "ok", "thanks", "thank", "please", "sorry", "also", "very", "too", "its",
    "our", "has", "had", "did", "does", "got", "get", "let", "one", "two", "see", "know", "she",
    "him", "her", "his", "they", "really", "going", "need", "back", "time", "day", "today",
];

const URGENT_TERMS: &[(&str, f64)] = &[
    ("urgent", 0.9),
    ("asap", 0.95),
    ("emergency", 1.0),
    ("immediately", 0.85),
    ("hospital", 0.95),
    ("doctor", 0.65),
    ("stuck", 0.7),
    ("late", 0.45),
    ("help", 0.65),
    ("call me", 0.6),
    ("important", 0.6),
    ("deadline", 0.75),
    ("tonight", 0.4),
    ("waiting", 0.55),
    ("missed", 0.5),
    ("cancel", 0.5),
    ("confirm", 0.45),
    ("payment", 0.55),
    ("bill", 0.45),
    ("flight", 0.7),
    ("airport", 0.65),
];

const POSITIVE_TERMS: &[&str] = &[
    "thanks", "thank", "great", "awesome", "love", "happy", "good", "appreciate", "wonderful",
    "glad", "perfect", "excited", "congrats", "nice", "safe", "well", "cheers", "kind",
];

const NEGATIVE_TERMS: &[&str] = &[
    "sorry", "late", "problem", "issue", "broken", "angry", "upset", "bad", "wrong", "missed",
    "delay", "stuck", "sick", "hurt", "cancel", "fail", "failed", "worried", "urgent", "stress",
];

/// Tokenizes text into lowercase alphanumeric words >= 2 chars, excluding stop words.
pub fn tokenize(text: &str) -> Vec<String> {
    let stop: HashSet<&str> = STOP_WORDS.iter().copied().collect();
    let mut tokens = Vec::new();
    let mut current = String::new();
    for ch in text.chars() {
        if ch.is_alphanumeric() {
            for lc in ch.to_lowercase() {
                current.push(lc);
            }
        } else if !current.is_empty() {
            if current.chars().count() >= 2 && !stop.contains(current.as_str()) {
                tokens.push(std::mem::take(&mut current));
            } else {
                current.clear();
            }
        }
    }
    if !current.is_empty() && current.chars().count() >= 2 && !stop.contains(current.as_str()) {
        tokens.push(current);
    }
    tokens
}

/// Computes TF-IDF + substring boost ranking for `search_messages`.
pub fn search_messages_tfidf(messages: &[MsgRecord], query: &str, limit: usize) -> Vec<SearchHit> {
    let q_lower = query.trim().to_ascii_lowercase();
    if q_lower.is_empty() || messages.is_empty() {
        return Vec::new();
    }
    let q_tokens = tokenize(query);
    let q_set: HashSet<&str> = q_tokens.iter().map(|s| s.as_str()).collect();
    let doc_count = messages.len() as f64;

    let mut df: HashMap<String, usize> = HashMap::new();
    let mut doc_tokens: Vec<Vec<String>> = Vec::with_capacity(messages.len());

    for msg in messages {
        let mut combined = String::with_capacity(msg.body.len() + msg.display_name.len() + 1);
        combined.push_str(&msg.display_name);
        combined.push(' ');
        combined.push_str(&msg.body);
        let toks = tokenize(&combined);
        let unique: HashSet<&str> = toks.iter().map(|s| s.as_str()).collect();
        for t in unique {
            if q_set.contains(t) {
                *df.entry(t.to_string()).or_insert(0) += 1;
            }
        }
        doc_tokens.push(toks);
    }

    let mut hits = Vec::new();
    for (idx, msg) in messages.iter().enumerate() {
        let toks = &doc_tokens[idx];
        let mut score = 0.0;

        if !toks.is_empty() && !q_set.is_empty() {
            let mut tf: HashMap<&str, usize> = HashMap::new();
            for t in toks {
                if q_set.contains(t.as_str()) {
                    *tf.entry(t.as_str()).or_insert(0) += 1;
                }
            }
            for (term, count) in tf {
                let doc_freq = *df.get(term).unwrap_or(&1) as f64;
                let idf = ((doc_count + 1.0) / (doc_freq + 1.0)).ln() + 1.0;
                score += (count as f64 / toks.len() as f64) * idf;
            }
        }

        let body_lower = msg.body.to_ascii_lowercase();
        let name_lower = msg.display_name.to_ascii_lowercase();
        if body_lower.contains(&q_lower) {
            score += 1.5;
        }
        if name_lower.contains(&q_lower) {
            score += 2.0;
        }

        if score > 0.0 {
            hits.push(SearchHit {
                id: msg.id,
                thread_id: msg.thread_id,
                score,
            });
        }
    }

    hits.sort_by(|a, b| b.score.partial_cmp(&a.score).unwrap_or(std::cmp::Ordering::Equal));
    hits.truncate(limit.max(1));
    hits
}

/// Logistic urgency score in [0.0, 1.0] computed from lexicon weights, punctuation, and caps ratio.
pub fn score_urgency(text: &str) -> f64 {
    if text.trim().is_empty() {
        return 0.0;
    }
    let lower = text.to_ascii_lowercase();
    let mut z = -2.2_f64;

    for (term, weight) in URGENT_TERMS {
        if lower.contains(term) {
            z += weight * 1.9;
        }
    }

    let exclamations = text.chars().filter(|&c| c == '!').count();
    let questions = text.chars().filter(|&c| c == '?').count();
    z += (exclamations.min(3) as f64) * 0.35;
    z += (questions.min(3) as f64) * 0.18;

    let alpha: Vec<char> = text.chars().filter(|c| c.is_ascii_alphabetic()).collect();
    if alpha.len() >= 8 {
        let caps_ratio = alpha.iter().filter(|c| c.is_ascii_uppercase()).count() as f64 / alpha.len() as f64;
        if caps_ratio > 0.6 {
            z += 0.85;
        }
    }

    sigmoid(z)
}

/// Sentiment score in [-1.0, 1.0].
pub fn score_sentiment(text: &str) -> f64 {
    let tokens = tokenize(text);
    if tokens.is_empty() {
        return 0.0;
    }
    let pos_set: HashSet<&str> = POSITIVE_TERMS.iter().copied().collect();
    let neg_set: HashSet<&str> = NEGATIVE_TERMS.iter().copied().collect();

    let mut pos = 0.0_f64;
    let mut neg = 0.0_f64;
    for t in &tokens {
        if pos_set.contains(t.as_str()) {
            pos += 1.0;
        } else if neg_set.contains(t.as_str()) {
            neg += 1.0;
        }
    }
    let total = pos + neg;
    if total == 0.0 {
        0.0
    } else {
        (pos - neg) / total
    }
}

/// Computes the complete on-device analytics report and personalized recommendations.
pub fn compute_analytics(messages: &[MsgRecord], now_ms: i64, configured_delay_minutes: i32) -> AnalyticsReport {
    let mut total_incoming = 0usize;
    let mut total_outgoing = 0usize;
    let mut total_ai_replies = 0usize;
    let mut unread_count = 0usize;
    let mut hourly = [0usize; 24];
    let mut keyword_freq: HashMap<String, usize> = HashMap::new();
    let mut sentiment_sum = 0.0_f64;
    let mut sentiment_n = 0usize;

    let mut by_thread: HashMap<i64, Vec<&MsgRecord>> = HashMap::new();
    for msg in messages {
        if msg.is_incoming {
            total_incoming += 1;
            if !msg.is_read {
                unread_count += 1;
            }
            sentiment_sum += score_sentiment(&msg.body);
            sentiment_n += 1;
            for tok in tokenize(&msg.body) {
                if tok.chars().count() >= 4 {
                    *keyword_freq.entry(tok).or_insert(0) += 1;
                }
            }
        } else {
            total_outgoing += 1;
            if msg.is_ai_reply {
                total_ai_replies += 1;
            }
        }

        let secs = (msg.timestamp_ms / 1000).rem_euclid(86_400);
        let hour = (secs / 3_600) as usize;
        if hour < 24 {
            hourly[hour] += 1;
        }

        by_thread.entry(msg.thread_id).or_default().push(msg);
    }

    let mut all_response_mins: Vec<f64> = Vec::new();
    let mut contact_insights: Vec<ContactInsight> = Vec::new();

    for (_tid, mut thread_msgs) in by_thread {
        thread_msgs.sort_by_key(|m| m.timestamp_ms);
        let first = thread_msgs[0];
        let mut inc = 0usize;
        let mut out = 0usize;
        let mut pending_incoming_ts: Option<i64> = None;
        let mut response_mins: Vec<f64> = Vec::new();
        let mut urgency_max = 0.0_f64;
        let mut s_sum = 0.0_f64;
        let mut s_cnt = 0usize;

        for m in &thread_msgs {
            if m.is_incoming {
                inc += 1;
                if pending_incoming_ts.is_none() {
                    pending_incoming_ts = Some(m.timestamp_ms);
                }
                let u = score_urgency(&m.body);
                if u > urgency_max {
                    urgency_max = u;
                }
                s_sum += score_sentiment(&m.body);
                s_cnt += 1;
            } else {
                out += 1;
                if !m.is_ai_reply {
                    if let Some(in_ts) = pending_incoming_ts.take() {
                        let diff_min = (m.timestamp_ms - in_ts) as f64 / 60_000.0;
                        if diff_min >= 0.0 && diff_min <= 72.0 * 60.0 {
                            response_mins.push(diff_min);
                            all_response_mins.push(diff_min);
                        }
                    }
                }
            }
        }

        let avg_resp = if response_mins.is_empty() {
            0.0
        } else {
            response_mins.iter().sum::<f64>() / response_mins.len() as f64
        };

        let neglect_risk = if let Some(in_ts) = pending_incoming_ts {
            let age_min = ((now_ms - in_ts).max(0) as f64) / 60_000.0;
            let threshold = configured_delay_minutes.max(1) as f64;
            ((age_min / threshold) * (0.65 + urgency_max * 0.55)).clamp(0.0, 1.0)
        } else {
            0.0
        };

        let is_short = crate::phone::is_short_code_or_alphanumeric(&first.address);
        let recommend_allow = !first.is_allow_listed
            && !is_short
            && inc >= 2
            && (avg_resp >= 90.0 || urgency_max >= 0.55 || out >= 1);

        let reason = if recommend_allow {
            if avg_resp >= 180.0 {
                format!("Average reply time is {:.0}m — good candidate for auto-reply.", avg_resp)
            } else if urgency_max >= 0.55 {
                "Frequent urgent messages detected from this contact.".to_string()
            } else {
                "Active two-way contact not yet on the allow-list.".to_string()
            }
        } else if first.is_allow_listed {
            "Already allow-listed.".to_string()
        } else {
            String::new()
        };

        let suggested_delay = if urgency_max >= 0.7 {
            120
        } else if avg_resp > 240.0 {
            240
        } else if avg_resp >= 60.0 {
            (avg_resp * 1.15).round().clamp(60.0, 360.0) as i32
        } else {
            configured_delay_minutes.max(60)
        };

        contact_insights.push(ContactInsight {
            address: first.address.clone(),
            display_name: if first.display_name.is_empty() {
                first.address.clone()
            } else {
                first.display_name.clone()
            },
            incoming_count: inc,
            outgoing_count: out,
            avg_response_minutes: (avg_resp * 10.0).round() / 10.0,
            urgency_score: (urgency_max * 100.0).round() / 100.0,
            sentiment_score: if s_cnt == 0 {
                0.0
            } else {
                ((s_sum / s_cnt as f64) * 100.0).round() / 100.0
            },
            neglect_risk: (neglect_risk * 100.0).round() / 100.0,
            recommend_allow_list: recommend_allow,
            recommendation_reason: reason,
            suggested_delay_minutes: suggested_delay,
        });
    }

    contact_insights.sort_by(|a, b| {
        b.neglect_risk
            .partial_cmp(&a.neglect_risk)
            .unwrap_or(std::cmp::Ordering::Equal)
            .then_with(|| (b.incoming_count + b.outgoing_count).cmp(&(a.incoming_count + a.outgoing_count)))
    });

    let median_reply = if all_response_mins.is_empty() {
        0.0
    } else {
        all_response_mins.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
        let mid = all_response_mins.len() / 2;
        if all_response_mins.len() % 2 == 0 {
            (all_response_mins[mid - 1] + all_response_mins[mid]) / 2.0
        } else {
            all_response_mins[mid]
        }
    };

    let peak_hour = hourly
        .iter()
        .enumerate()
        .max_by_key(|&(_, count)| count)
        .map(|(h, _)| h as u32)
        .unwrap_or(12);

    let mut kw_vec: Vec<(String, usize)> = keyword_freq.into_iter().collect();
    kw_vec.sort_by(|a, b| b.1.cmp(&a.1).then_with(|| a.0.cmp(&b.0)));
    let top_keywords: Vec<String> = kw_vec.into_iter().take(8).map(|(k, _)| k).collect();

    let rec_global_delay = if median_reply >= 180.0 {
        240
    } else if median_reply >= 60.0 {
        ((median_reply * 1.5).round() as i32).clamp(120, 360)
    } else {
        240
    };

    let mut recs: Vec<String> = Vec::new();
    let high_neglect: Vec<&ContactInsight> = contact_insights
        .iter()
        .filter(|c| c.neglect_risk >= 0.65)
        .take(2)
        .collect();
    for c in high_neglect {
        recs.push(format!(
            "Unanswered thread from {} is nearing or past your {}m window.",
            c.display_name, configured_delay_minutes
        ));
    }

    let allow_candidates = contact_insights
        .iter()
        .filter(|c| c.recommend_allow_list)
        .count();
    if allow_candidates > 0 {
        recs.push(format!(
            "{} frequent contact(s) look like strong candidates for your allow-list.",
            allow_candidates
        ));
    }

    if median_reply > 0.0 && (rec_global_delay - configured_delay_minutes).abs() >= 45 {
        recs.push(format!(
            "Your median reply time is {:.0}m; consider setting the auto-reply delay to {}m.",
            median_reply, rec_global_delay
        ));
    }

    if unread_count >= 3 {
        recs.push(format!(
            "You have {} unread messages — ask the Assistant to summarize them in one glance.",
            unread_count
        ));
    }

    AnalyticsReport {
        total_messages: messages.len(),
        total_incoming,
        total_outgoing,
        total_ai_replies,
        unread_count,
        median_reply_minutes: (median_reply * 10.0).round() / 10.0,
        peak_hour_of_day: peak_hour,
        hourly_distribution: hourly,
        top_keywords,
        overall_sentiment: if sentiment_n == 0 {
            0.0
        } else {
            ((sentiment_sum / sentiment_n as f64) * 100.0).round() / 100.0
        },
        recommended_global_delay_minutes: rec_global_delay,
        contact_insights: contact_insights.into_iter().take(20).collect(),
        actionable_recommendations: recs,
    }
}

fn sigmoid(x: f64) -> f64 {
    1.0 / (1.0 + (-x).exp())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn scores_urgency_and_sentiment() {
        assert!(score_urgency("URGENT!! Call me ASAP emergency") > 0.8);
        assert!(score_urgency("See you next week") < 0.25);
        assert!(score_sentiment("Thanks so much, that is awesome!") > 0.5);
        assert!(score_sentiment("Sorry, problem and delay again") < -0.5);
    }

    #[test]
    fn searches_with_tfidf() {
        let msgs = vec![
            MsgRecord {
                id: 1,
                thread_id: 10,
                address: "+15551112222".into(),
                display_name: "Sam".into(),
                body: "Don't forget the rent receipt on Friday".into(),
                timestamp_ms: 1_000_000,
                is_incoming: true,
                is_read: true,
                is_ai_reply: false,
                is_allow_listed: true,
            },
            MsgRecord {
                id: 2,
                thread_id: 11,
                address: "+15553334444".into(),
                display_name: "Jo".into(),
                body: "Coffee later?".into(),
                timestamp_ms: 1_100_000,
                is_incoming: true,
                is_read: false,
                is_ai_reply: false,
                is_allow_listed: false,
            },
        ];
        let hits = search_messages_tfidf(&msgs, "rent", 5);
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].id, 1);
    }
}
