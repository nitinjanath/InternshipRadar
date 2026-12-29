// Internship Radar autofill: decides which of your details belongs in a form field, from the field's label.
// Pure functions with no DOM access, so they can be unit-tested with `node --test extension/`.
// Loaded before content.js in Chrome (as self.RadarFields) and with require() in tests.
(function (root) {
  'use strict'

  // Questions we never answer for you: demographic (EEO) questions, and anything about how you heard of the job.
  const NEVER = /\b(gender|race|ethnic\w*|hispanic|latin[oax]\w*|veteran|disabilit\w*|pronouns?|sexual\w*|orientation|transgender)\b|how did you hear|heard about|\breferr/i

  // First match wins, so more specific rules come first.
  const RULES = [
    ['authorizedWithoutSponsorship', /authori[sz]ed to work.*without.*sponsor|without.*sponsor.*authori[sz]ed/i],
    ['needsSponsorship', /sponsor/i],
    ['workAuthorized', /authori[sz]ed to work|eligible to work|legally (authori[sz]ed|permitted|able) to work|right to work/i],
    ['firstName', /^(preferred )?first name|^given name|^preferred name/i],
    ['lastName', /^(last|family) name|^surname/i],
    ['fullName', /^(full|legal) name|^name$|^your name$/i],
    ['email', /e-?mail/i],
    ['phone', /phone|mobile number/i],
    ['linkedin', /linked\s*in/i],
    ['github', /git\s*hub/i],
    ['website', /website|portfolio|personal (site|url|page)/i],
    ['gpa', /\bgpa\b|grade point/i],
    ['gradYear', /graduat\w*\s*(year|date)|expected graduation|when do you (expect to )?graduate|class of/i],
    ['school', /\b(school|university|college|institution)\b/i],
    ['major', /\bmajor\b|field of study|area of study|discipline/i],
    ['degree', /\bdegree\b/i],
    ['city', /location \(city\)|^city\b|current (city|location)|where are you (currently )?(located|based)|^location$/i],
  ]

  /** True for questions the extension never fills or drafts (demographics, how you heard about the job). */
  function isSensitive(label) {
    return NEVER.test(cleanLabel(label))
  }

  /** Tidy a label: drop required-markers like * and ✱, collapse spaces. */
  function cleanLabel(text) {
    return String(text || '').replace(/[*✱]/g, ' ').replace(/\s+/g, ' ').trim()
  }

  /**
   * Which detail a field asks for, or null. `label` is the visible question; `name` and `id` are the field's
   * HTML attributes, used when the label is missing (Lever names its link fields urls[LinkedIn] etc).
   */
  function classify(label, name, id) {
    const text = cleanLabel(label)
    if (NEVER.test(text)) return null
    for (const [key, pattern] of RULES) {
      if (pattern.test(text)) return key
    }
    const attr = `${name || ''} ${id || ''}`.toLowerCase()
    if (/(^|\W)first_?name/.test(attr)) return 'firstName'
    if (/(^|\W)last_?name/.test(attr)) return 'lastName'
    if (/(^|\s)name(\s|$)/.test(attr)) return 'fullName'
    if (/email/.test(attr)) return 'email'
    if (/phone/.test(attr)) return 'phone'
    if (/linkedin/.test(attr)) return 'linkedin'
    if (/github/.test(attr)) return 'github'
    if (/portfolio|website/.test(attr)) return 'website'
    return null
  }

  const DEGREE_WORDS = { bachelors: "Bachelor's", masters: "Master's", phd: 'PhD' }

  /**
   * The value to fill for a key, from GET /api/autofill/extension/fill-data. Text for text fields; true/false
   * for yes/no questions; null when you haven't given that detail (the field is then left alone).
   */
  function valueFor(key, data) {
    const d = (data && data.details) || {}
    const text = (v) => (v === undefined || v === null || String(v).trim() === '' ? null : String(v).trim())
    switch (key) {
      case 'firstName': return text(d.firstName)
      case 'lastName': return text(d.lastName)
      case 'fullName': return text(`${d.firstName || ''} ${d.lastName || ''}`)
      case 'email': return text(data && data.email)
      case 'phone': return text(d.phone)
      case 'linkedin': return text(d.linkedinUrl)
      case 'github': return text(d.githubUrl)
      case 'website': return text(d.websiteUrl)
      case 'school': return text(d.school)
      case 'major': return text(d.major)
      case 'gpa': return text(d.gpa)
      case 'city': return text(d.city)
      case 'gradYear': return text(data && data.gradYear)
      case 'degree': return text(DEGREE_WORDS[data && data.degree])
      case 'workAuthorized': return typeof d.workAuthorized === 'boolean' ? d.workAuthorized : null
      case 'needsSponsorship': return typeof d.needsSponsorship === 'boolean' ? d.needsSponsorship : null
      case 'authorizedWithoutSponsorship':
        return typeof d.workAuthorized === 'boolean' && typeof d.needsSponsorship === 'boolean'
          ? d.workAuthorized && !d.needsSponsorship
          : null
      default: return null
    }
  }

  /**
   * Which choice in a dropdown or radio group matches a value. Yes/no answers match options starting with
   * "Yes"/"No"; text matches an option that contains it (case-insensitive). Returns the index, or -1.
   */
  function pickOption(optionTexts, value) {
    const options = optionTexts.map((t) => cleanLabel(t).toLowerCase())
    if (typeof value === 'boolean') {
      const want = value ? /^yes\b/ : /^no\b/
      return options.findIndex((o) => want.test(o))
    }
    const v = String(value).toLowerCase()
    let i = options.findIndex((o) => o === v)
    if (i === -1) i = options.findIndex((o) => o.length > 0 && (o.includes(v) || v.includes(o)))
    if (i === -1 && /bachelor/.test(v)) i = options.findIndex((o) => /bachelor|b\.?s\b|b\.?a\b|undergrad/.test(o))
    if (i === -1 && /master/.test(v)) i = options.findIndex((o) => /master|m\.?s\b/.test(o))
    if (i === -1 && /phd/.test(v)) i = options.findIndex((o) => /ph\.?d|doctor/.test(o))
    return i
  }

  const api = { classify, valueFor, pickOption, cleanLabel, isSensitive }
  if (typeof module === 'object' && module.exports) module.exports = api
  else root.RadarFields = api
})(typeof self !== 'undefined' ? self : this)
