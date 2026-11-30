# User stories + Gherkin

## Story format (INVEST: Independent, Negotiable, Valuable, Estimable, Small, Testable)
As a <role>, I want <capability>, so that <benefit>.

## Scenarios (one per AC)
```gherkin
Feature: <name>
  Scenario: AC-1 <happy path>
    Given <precondition with concrete data>
    When <single action>
    Then <observable outcome with concrete values>

  Scenario Outline: AC-2 <boundary>
    Given a cart with <n> items
    When the user checks out
    Then the result is <status>
    Examples:
      | n  | status   |
      | 0  | rejected |
      | 1  | accepted |
      | 50 | accepted |
      | 51 | rejected |
```
Rules: one When per scenario; concrete values, no "valid"/"some"; at least one negative and one boundary scenario per story. Gherkin lines map 1:1 to the Karate/RestAssured tests later.
