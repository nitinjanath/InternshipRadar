// Run with: node --test extension/
const { test } = require('node:test')
const assert = require('node:assert/strict')
const { classify, valueFor, pickOption, isSensitive } = require('./fields.js')

test('real Greenhouse labels (Figma internship form)', () => {
  const cases = {
    'First Name*': 'firstName',
    'Last Name*': 'lastName',
    'Email*': 'email',
    'Phone*': 'phone',
    'Location (City)*': 'city',
    'Preferred First Name': 'firstName',
    'LinkedIn Profile*': 'linkedin',
    'Are you authorized to work in the country for which you applied? *': 'workAuthorized',
    'When do you expect to graduate with your PhD?*': 'gradYear',
    'Why do you want to join Figma?*': null,
    'Pronouns': null,
    'Gender': null,
    'Are you Hispanic/Latino?': null,
    'Veteran Status': null,
    'Additional Information': null,
  }
  for (const [label, key] of Object.entries(cases)) assert.equal(classify(label), key, label)
})

test('real Lever labels and field names (Palantir form)', () => {
  assert.equal(classify('Full name ✱', 'name'), 'fullName')
  assert.equal(classify('Current location ✱', 'location'), 'city')
  assert.equal(classify('LinkedIn URL', 'urls[LinkedIn]'), 'linkedin')
  assert.equal(classify('GitHub URL', 'urls[GitHub]'), 'github')
  assert.equal(classify('Portfolio URL', 'urls[Portfolio]'), 'website')
  assert.equal(classify('Current company', 'org'), null)
  assert.equal(classify('Name Pronunciation | How do you pronounce your name?'), null)
  assert.equal(classify('Preferred Name | What would you like us to call you?'), 'firstName')
  assert.equal(classify('Are you legally authorized to work in the country for which you are applying?'), 'workAuthorized')
  assert.equal(classify('Will you now or in the future require sponsorship for employment visa status?'), 'needsSponsorship')
  assert.equal(classify('Which university are you currently attending or did you last attend?'), 'school')
  assert.equal(classify('Please tell us how you heard about this opportunity. ✱'), null)
  assert.equal(classify('What has been your favorite project or proudest accomplishment? Why?'), null)
})

test('a question about authorization without sponsorship needs both answers', () => {
  const key = classify('Are you legally authorized to work in the US without employer sponsorship?')
  assert.equal(key, 'authorizedWithoutSponsorship')
  const data = (a, s) => ({ details: { workAuthorized: a, needsSponsorship: s } })
  assert.equal(valueFor(key, data(true, false)), true)
  assert.equal(valueFor(key, data(true, true)), false)
  assert.equal(valueFor(key, data(true, null)), null)
})

test('field names are used when there is no label', () => {
  assert.equal(classify('', 'first_name', 'first_name'), 'firstName')
  assert.equal(classify('', '', 'email'), 'email')
})

test('values come from fill-data, and missing details are left alone', () => {
  const data = {
    email: 'ada@example.com', gradYear: 2029, degree: 'bachelors',
    details: { firstName: 'Ada', lastName: 'Lovelace', phone: '', workAuthorized: true, needsSponsorship: null },
  }
  assert.equal(valueFor('fullName', data), 'Ada Lovelace')
  assert.equal(valueFor('email', data), 'ada@example.com')
  assert.equal(valueFor('gradYear', data), '2029')
  assert.equal(valueFor('degree', data), "Bachelor's")
  assert.equal(valueFor('phone', data), null)
  assert.equal(valueFor('workAuthorized', data), true)
  assert.equal(valueFor('needsSponsorship', data), null)
})

test('options are matched for yes/no and text answers', () => {
  assert.equal(pickOption(['Select...', 'Yes', 'No'], true), 1)
  assert.equal(pickOption(['Yes, I am', 'No, I am not'], false), 1)
  assert.equal(pickOption(['High school', "Bachelor's Degree", "Master's Degree"], "Bachelor's"), 1)
  assert.equal(pickOption(['2026', '2027', '2028', '2029'], '2029'), 3)
  assert.equal(pickOption(['Yes', 'No'], 'Maybe'), -1)
})

test('demographic questions are sensitive, but ordinary words that contain them are not', () => {
  assert.equal(isSensitive('What is your race/ethnicity?'), true)
  assert.equal(isSensitive('Disability Status'), true)
  assert.equal(isSensitive('Describe a time you embraced a hard trace of a bug'), false)
  assert.equal(isSensitive('Preferred First Name'), false)
})
