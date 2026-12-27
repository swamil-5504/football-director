export type Id = number

export interface ClubLite { id: Id; name: string; code: string; primaryColor: string; secondaryColor: string }
export interface ClubChoice extends ClubLite { country: string; stadium: string | null; capacity: number | null; founded: number | null; reputation: number; leagueId: number; league: string; tier: number; players: number; generated: number; leagueRank: number }
export interface CareerCard { id: Id; name: string; /** False in a career somebody else began. */ host?: boolean; places: number; managerName: string; today: string; seasonYear: number; playedAt: string; club: string; code: string; primaryColor: string; secondaryColor: string }
export interface Fixture {
  id: Id; seasonId: Id; stage: string; round: number; tie: number; ties: number | null; leg: number; matchDate: string; matchTime: string; status: string; neutral: boolean; competition: string; competitionType: string; competitionId: number
  homeId: Id; home: string; homeCode: string; homePrimary: string; homeSecondary: string; stadium: string | null; awayId: Id; away: string; awayCode: string; awayPrimary: string; awaySecondary: string
  homeGoals: number | null; awayGoals: number | null; normalHome: number | null; normalAway: number | null; extraTime: boolean | null; shootoutHome: number | null; shootoutAway: number | null; resultType: string | null; revision: number | null; homeXg: number | null; awayXg: number | null
}
export interface Career { id: Id; name: string; places: number; managerName: string; managerNationality: string; style: string; today: string; seasonYear: number; clubId: Id; club: string; code: string; primaryColor: string; secondaryColor: string; stadium: string | null; dismissed?: string | null; dismissal?: string | null; seasonLabel: string; seasonOver: boolean; liveFixture: Id | null; dueFixture: Fixture | null }
export interface SeasonReview { label: string; nextLabel: string; over: boolean; league: { seasonId: Id; competitionId: Id; competition: string; position: number; clubs: number; played: number; wins: number; draws: number; losses: number; goalsFor: number; goalsAgainst: number; points: number; champion: boolean | null; promoted: boolean | null; relegated: boolean | null; qualification: string | null; target: number | null } | null; honours: { seasonId: Id; competitionId: Id; competition: string; type: string; country: string; winnerId: Id | null; winner: string | null; code: string; primaryColor: string; secondaryColor: string; points: number | null }[]; cups: (Fixture & { cup: string; won: boolean | null })[]; players: { id: Id; name: string; position: string; apps: number; goals: number; assists: number; rating: number }[] }
export interface NewsItem { id: Id; newsDate: string; kind: string; title: string; body: string; fixtureId: Id | null; source: string | null; journalist: string | null; publication: string | null }
export interface Portal {
  upcoming: Fixture[]; recent: Fixture[]; news: NewsItem[]
  standing: { position: number; clubs: number; officialPoints: number; played: number; wins: number; draws: number; losses: number; goalsFor: number; goalsAgainst: number; competition: string; seasonId: Id } | null
  table: { position: number; clubId: Id; played: number; goalDifference: number; officialPoints: number; form: string; name: string; code: string; primaryColor: string; secondaryColor: string }[]
  absences: { id: Id; name: string; positions: string; injury: string | null; injuredUntil: string | null; suspendedMatches: number }[]
  squad: { players: number; condition: number; morale: number; tired: number }
  leaders: { id: Id; name: string; goals: number; assists: number; rating: number; apps: number }[]
}
export interface SquadPlayer {
  id: Id; name: string; shirt: number | null; age: number; nationality: string; nationality2: string | null; positions: string; positionsSource: string; foot: string; height: number | null; source: string; ability: number; potential: number; condition: number; morale: number
  injury: string | null; injuredUntil: string | null; suspendedMatches: number; registered: boolean; listed: string; parentId: Id | null; contractUntil: string; wage: number; value: number; apps: number; goals: number; assists: number; minutes: number; rating: number | null
}
export interface Squad extends ClubLite { country: string; stadium: string | null; capacity: number | null; founded: number | null; reputation: number; players: SquadPlayer[] }
export interface PlayerMatch {
  fixtureId: Id; playerId: Id; clubId: Id; started: boolean; minutes: number; rating: number; goals: number; assists: number; xg: number; xa: number; shots: number; shotsOnTarget: number; keyPasses: number; passes: number; passesCompleted: number; progressivePasses: number; progressiveCarries: number
  dribbles: number; dribblesCompleted: number; tackles: number; interceptions: number; clearances: number; aerials: number; aerialsWon: number; yellows: number; reds: number; saves: number; conceded: number; goalsPrevented: number; distance: number
}
export interface PlayerProfile {
  id: Id; externalId: string | null; name: string; dob: string; age: number; nationality: string; nationality2: string | null; height: number | null; weight: number | null; foot: string; footSource: string; positions: string; positionsSource: string; joined: string | null; caps: number; source: string; attributesSource: string
  shirt: number | null; clubId: Id | null; club: string; code: string | null; primaryColor: string | null; secondaryColor: string | null; registered: boolean; listed: string; parentId: Id | null; attributes: Record<string, number>; ability: number; potential: number; condition: number; morale: number; injury: string | null; injuredUntil: string | null; suspendedMatches: number; seasonYellows: number; contractUntil: string; wage: number; value: number
  abilityRange: Estimate; potentialRange: Estimate; knowledge: number; confidence: PlayerReport['confidence']; suitability: { position: string; rating: number; familiarity: number }[]; keyAttributes: string[]
  matches: (PlayerMatch & { matchDate: string; homeId: Id; home: string; homeCode: string; away: string; awayCode: string; homeGoals: number; awayGoals: number; competition: string })[]
  seasons: { seasonYear: number; competition: string; club: string; apps: number; minutes: number; goals: number; assists: number; xg: number; xa: number; rating: number }[]
}

export interface TeamInstructions {
  mentality: number; passing: string; tempo: number; width: number; playOutFromBack: boolean; passIntoSpace: boolean; workBallIntoBox: boolean; earlyCrosses: boolean; overlap: boolean; underlap: boolean; focus: string
  onLoss: string; onWin: string; distribution: string; distributeQuickly: boolean; block: string; line: string; pressing: number; defensiveWidth: number; triggerPress: boolean; preventShortGk: boolean; trap: string; marking: string; lineBehaviour: string
}
export interface Slot { x: number; y: number; role: string; duty: string; instructions: string[] }
export interface Tactic { name: string; formation: string; slots: Slot[]; instructions: TeamInstructions }
export interface TacticView { id: Id; name: string; active: boolean; familiarity: number; tactic: Tactic; starters: (Id | null)[]; bench: Id[] }
export interface Shape { phase: string; label: string; points: { x: number; y: number }[] }
export interface Preview { shapes: Record<string, Shape>; slotPositions: string[]; ratings: { player: Id; rating: number; familiarity: number }[][]; warnings: string[] }
export interface Meta {
  roles: { id: string; label: string; code: string; line: string }[]; duties: string[]; instructions: { id: string; label: string }[]; positionLines: Record<string, string>
  formations: { name: string; slots: Slot[] }[]; styles: { id: string; label: string; instructions: TeamInstructions }[]; attributes: { id: string; group: string }[]
  sources: { name: string; url: string; licence: string; files: string; fetched: string }[]
}

export interface TeamStats {
  goals: number; xg: number; shots: number; shotsOnTarget: number; blockedShots: number; bigChances: number; possession: number; passes: number; passesCompleted: number; longPasses: number; crosses: number; crossesCompleted: number; throughBalls: number; throughBallsCompleted: number; progressivePasses: number; progressiveCarries: number
  finalThirdEntries: number; boxEntries: number; recoveries: number; highTurnovers: number; highTurnoverShots: number; ppda: number; tackles: number; tackleAttempts: number; interceptions: number; clearances: number; blocks: number; dribbles: number; dribblesCompleted: number; aerialsWon: number; aerials: number; saves: number; fouls: number
  yellows: number; reds: number; offsides: number; corners: number; setPieceXg: number; counterXg: number; distanceKm: number; sprintKm: number; endCondition: number; leftShare: number; centreShare: number; rightShare: number; buildUpCompletion: number; fieldTilt: number
}
export interface Line { seq: number; period: number; second: number; side: number; level: 'KEY' | 'HIGHLIGHT' | 'DETAIL'; type: string; text: string }
export interface Shot { seq: number; side: number; minute: number; player: Id; x: number; y: number; xg: number; outcome: string }
export interface OnPitch { id: Id; name: string; shirt: number; slot: number; condition: number; yellows: number; x: number; y: number; rating: number; goals: number; role: string }
export interface LiveSide { clubId: Id; name: string; tactic: Tactic; players: OnPitch[]; bench: { id: Id; name: string; shirt: number; position: string; condition: number }[]; subsUsed: number; stats: TeamStats }
export interface Live { fixtureId: Id; mySide: number; finished: boolean; clock: number; period: number; homeGoals: number; awayGoals: number; possessionSide: number; ballX: number; ballY: number; sides: LiveSide[]; commentary: Line[]; momentum: number[]; shots: Shot[]; weather: string; together: { drives: boolean; running: boolean; bothHere: boolean; stoppedByMe: boolean } | null }
export interface Friend { clubId: Id; club: string; code: string; manager: string; host: boolean; you: boolean; today: string; simulating: boolean; away: boolean; matchToday: boolean }
export interface FriendsTable { places: number; code: string; league: number | null; today: string; friends: Friend[]; addresses: string[] }
/** What a friend with the code can choose from. */
export interface Invitation { host: string; places: number; joined: number; clubs: (ClubLite & { country: string; stadium: string | null; capacity: number | null; founded: number | null; league: string; tier: number; players: number; leagueRank: number; takenBy: string | null })[] }
export interface Track { player: Id; side: number; started: boolean; minutes: number; distanceKm: number; sprintKm: number; endCondition: number; avgX: number; avgY: number; heat: number[]; injured: boolean; sentOff: boolean }
export interface Report extends Fixture {
  fullRecord: boolean; homeStats?: TeamStats; awayStats?: TeamStats; players?: (PlayerMatch & { name: string; shirt: number | null; positions: string })[]
  corrections: { oldHome: number | null; oldAway: number | null; newHome: number; newAway: number; reason: string; decided: string }[]
  occasion?: { referee: string; attendance: number; var: boolean; conditions: { temperatureC: number; rain: number; snow: number; windMs: number } } | null
  mySide?: number; commentary?: Line[]; timeline?: { minute: number; home: number; away: number }[]; momentum?: number[]; shots?: Shot[]; networks?: { from: Id; to: Id; passes: number }[][]; tracks?: Track[]; tactics?: Tactic[]; shapes?: Record<string, string>[]
  defensive?: { side: number; x: number; y: number; type: string; player: Id }[]; insights?: { tone: 'GOOD' | 'BAD' | 'NEUTRAL'; title: string; text: string }[]
}

export interface CompetitionRow { id: number; code: string; name: string; country: string; type: string; tier: number | null; seasonId: Id; status: string; currentMatchday: number; winner: string | null; matchdays: number | null; mine: boolean }
export interface FormInfo { lastFive: string[]; pointsLastFive: number; pointsLastTen: number; winPercent: number; drawPercent: number; lossPercent: number; winningStreak: number; unbeatenStreak: number; losingStreak: number }
export interface TableRow { position: number; clubId: Id; club: string; code: string; primary: string; secondary: string; played: number; wins: number; draws: number; losses: number; goalsFor: number; goalsAgainst: number; goalDifference: number; sportingPoints: number; deducted: number; added: number; points: number; cleanSheets: number; fairPlay: number; goalsPerMatch: number; concededPerMatch: number; form: FormInfo; zone: string | null; shared: boolean }
export interface Adjustment { id: Id; clubId: Id; club: string; points: number; reason: string; authority: string; decided: string; status: string }
export interface LeagueTable { season: string; status: string; matchday: number; zones: { from: number; to: number; kind: string }[]; tieBreakers: string[]; reserveSides?: number[]; pointsRule: number[]; rows: TableRow[]; adjustments: Adjustment[] }
export interface Race { targets: { name: string; kind: string | null; from: number; to: number }[]; rows: { outlook: { club: Id; points: number; remaining: number; maximum: number; bestPosition: number; worstPosition: number }; club: string; position: number; verdicts: Record<string, string>; pointsToGuarantee: Record<string, number> }[]; leaderPoints: number }
export interface Leader { id: Id; name: string; club: string; code: string; primaryColor: string; secondaryColor: string; total: number; apps: number; minutes: number; xg: number; xa: number }
export interface SeasonInfo { id: Id; name: string; seasonYear: number; status: string; currentMatchday: number; winnerId: Id | null; winner: string | null }
export interface HistoryRow { clubId: Id; club: string; code: string; primaryColor: string; secondaryColor: string; finalPosition: number; played: number; wins: number; draws: number; losses: number; goalsFor: number; goalsAgainst: number; points: number; pointsDeducted: number; champion: boolean; promoted: boolean; relegated: boolean; qualification: string | null; route: string | null; seasonYear?: number; competition?: string; tier?: number }
export type TeamSeason = ClubLite & Record<string, number | string> & { clubId: Id; club: string }
export type PlayerSeason = Record<string, number | string | null> & { id: Id; name: string; position: string; clubId: Id; club: string; code: string; minutes: number; apps: number; rating: number }
export interface MediaIndex { players: Record<string, string>; badges: Record<string, string>; stadiums: Record<string, string> }
export interface Credit { kind: string; subject: string; author: string; licence: string; licenceUrl: string; page: string }

export interface Session { type: string; minutes: number; intensity: number }
export interface DevPlan { role: string | null; newPosition: string | null; attributes: string[]; mentor: boolean; rest: number }
export interface TrainingPlayer { id: Id; name: string; age: number; condition: number; readiness: number; workload: number; weeklyLoad: number; risk: 'NORMAL' | 'RAISED' | 'HIGH'; injured: boolean; attendance: number; understanding: number; learning: Record<string, number>; progress: Record<string, number>; plan: DevPlan | null; rating: number; change: number | null; total: number }
export interface SessionChoice { id: string; category: string; load: number; tactical: number; technical: number; risk: number; attributes: string[]; areas: string[] }
export interface TrainingDay { date: string; match: boolean; sessions: Session[]; note: string | null; chosen: boolean; load: number }
export interface Training { week: TrainingDay[]; players: TrainingPlayer[]; understanding: Record<string, number>; attendance: number; readiness: number; choices: SessionChoice[]; report: { done: number; every: number; day: string | null } }
export interface RoomPlayer { id: Id; name: string; age: number; rank: string; expects: string; expectedShare: number; actualShare: number; mood: string; trust: string; morale: number; assessment: string[]; promisedBy: string | null; promisedShare: number | null; captain: boolean }
export interface DressingRoom { players: RoomPlayer[]; bonds: { a: Id; nameA: string; b: Id; nameB: string; kind: string }[]; events: { id: Id; day: string; kind: string; playerId: Id; title: string; body: string }[]; cohesion: { value: number; together: number; relations: number; knowledge: number; mood: number; reasons: string[] } }

export type Confidence = 'LOW' | 'MEDIUM' | 'HIGH'
export interface Finding { topic: string; text: string; confidence: Confidence; evidence: string; measure: string; high: boolean; matches: number }
export interface ScoutReport { matches: number; latest: string | null; formation: string | null; findings: Finding[]; suggestions: { move: string; title: string; why: string; confidence: Confidence }[]; missing: string[] }
export interface MatchPlan { moves: string[]; markPlayer: Id | null }
export interface ScoutAnswer { advice: string; move: string | null; doing: boolean | null; now: string | null }
export interface Scouting { fixture: Id; club: Id; name: string; report: ScoutReport; answers: ScoutAnswer[]; players: { id: Id; name: string; positions: string; minutes: number; rating: number | null; strengths: string[]; weaknesses: string[]; key: boolean }[]; form: string[]; plan: MatchPlan | null; preparation: number }
export interface ScoutReview { plan: MatchPlan | null; review: { findings: { finding: Finding; verdict: 'RIGHT' | 'WRONG' | 'UNCLEAR'; actual: string }[]; moves: { move: string; result: string; helped: boolean | null }[]; summary: string } | null }
export interface TeamView { club: Id; season: number; profile: { matches: number; confidence: Confidence; metrics: { id: string; label: string; area: string; value: number; average: number; rank: number; teams: number }[]; advice: { title: string; text: string; evidence: string; weight: number }[] }; form: { fixture: Id; date: string; opponent: string; home: boolean; goals: number; conceded: number; xg: number; xga: number }[] }
export interface MapPoint { x: number; y: number; kind: string; outcome: string; xg: number; player: Id; fixture: Id }
export interface SeasonMaps { matches: number; heat: number[]; shots: MapPoint[]; defending: MapPoint[]; pressing: MapPoint[]; entries: MapPoint[]; average: { player: Id; name: string; x: number; y: number; minutes: number }[] }

export interface Routine { name: string; play: string; swing: string; jobs: Record<string, string>; familiarity: number }
export interface SetPiecePlan { corners: Routine[]; freeKicks: Routine[]; defence: { marking: string; onPosts: number; outlets: number }; takers: Id[]; penaltyTakers: Id[]; keeperHabit: string; freeKickTakers: Id[]; captains: Id[] }
/** How well a player suits each job, 1-100. */
export interface Candidate { id: Id; captain: number; penalties: number; corners: number; freeKicks: number }

export interface MarketPerson { id: Id; name: string; age: number; positions: string; nationality: string; clubId: Id | null; club: string; ability: number; potential: number; wage: number; value: number; contractUntil: string; listed: string; abilityRange: Estimate; potentialRange: Estimate; knowledge: number }
export interface Offer { fee: number; instalments: number; addOn: number; addOnMatches: number; sellOn: number }
export interface LoanTerms { fee: number; wageShare: number; minShare: number; until: string; recall: boolean; option: number | null; obligation: boolean; objective: string }
export interface Contract { wage: number; years: number; role: string; signingFee: number; appearance: number; goal: number; assist: number; cleanSheet: number; promotion: number; loyalty: number; rise: number; release: number | null }
export interface Deal { id: Id; player: MarketPerson; buying: boolean; kind: string; stage: string; other: string | null; offer: Offer | null; loan: LoanTerms | null; asking: number | null; demand: Contract | null; terms: Contract | null; created: string; answerBy: string | null; reason: string | null }
export interface Market {
  windowOpen: boolean; windowDays: number; balance: number; transferBudget: number; wageBudget: number; wages: number; deals: Deal[]
  loans: { playerId: Id; name: string; club: string; parent: string; since: string; until: string; terms: LoanTerms }[]; rumours: { day: string; stage: string; playerId: Id; title: string; body: string; certainty: number }[]
}
export interface Assessment {
  player: MarketPerson; priceLow: number | null; priceHigh: number | null; agent: string; agentStyle: string; agentRelation: string; role: string; wageEstimate: number; thoughts: { text: string; value: number }[]; interest: string; obstacle: string | null
  fit: { current: { score: number }; potential: { score: number }; contribution: number; styleMatch: number; gaps: { attribute: string; value: number; wanted: number; essential: boolean }[] } | null
}
export interface Answer { verdict: 'ACCEPT' | 'COUNTER' | 'REJECT'; counter: Contract | null; reason: string }
export interface Renewal { demand: Contract; agent: string; offersLeft: number }
export interface LedgerRow { day: string; kind: string; amount: number; playerId: Id | null; player: string | null; note: string }
export interface Registration {
  rules: { squad: number; exemptAge: number; otherMax: number; homegrown: number; nationals: number; loansIn: number }; own: boolean; windowDays: number; problems: string[]
  players: { id: Id; name: string; age: number; homegrown: boolean; national: boolean; needsPlace: boolean; registered: boolean }[]
}

// Managers
export interface Job { reputation: number; board: string; expected: number; position: number; club: { ambition: number; youth: number; patience: number; recruitment: string; money: string }; since: string; rivals: { managerId: Id; manager: string; club: string; matches: number; wins: number; draws: number; losses: number }[]; finalWarning: string | null; reviews: BoardReview[] }
export interface BoardReview { day: string; verdict: 'DELIGHTED' | 'SATISFIED' | 'CONCERNED' | 'IMPATIENT' | 'FINAL_WARNING' | 'DISMISSED'; position: number; expected: number; form: string; club: string }
export interface TrophyWon { seasonId: Id; seasonYear: number; competitionId: Id; code: string; competition: string; type: 'LEAGUE' | 'CUP' | 'EUROPE'; tier: number | null; country: string; clubId: Id; club: string; wonOn: string; points: number | null }
export interface ManagerProfile { id: Id; name: string; age: number; country: string; clubId: Id | null; club: string | null; since: string | null; position: string; reputation: number; style: string[] }
export interface ManagerSpell { clubId: Id; club: string; since: string; until: string | null; reason: string | null; note: string | null }
export interface Vacancy { clubId: Id; club: string; reputation: number; since: string; fillOn: string; offered: boolean; asked: boolean }
export interface Trend { seasonYear: number; philosophy: string; managers: number; success: number }
export interface RivalPlan { manager: string; changes: { title: string; why: string; confidence: string }[]; matchesWatched: number }

// Press and supporters
export interface Conference { id: Id; stage: 'BEFORE' | 'AFTER'; fixtureId: Id; day: string; questions: { number: number; journalist: string; publication: string; topic: string; text: string; player: Id | null }[]; answers: { number: number; tone: string; reaction: string }[] | null }
export interface Supporters { mood: string; manager: string; ticket: number; reasons: string[]; rivals: { clubId: Id; club: string; strength: number; name: string }[] }
export interface Journalist { id: Id; name: string; publication: string; reputation: number; favourite: string | null; manner: string; follows: string | null; relation: string }

// Staff
export interface StaffPerson { id: Id; name: string; age: number; country: string; role: string; job: string; skills: Record<string, number>; level: number; wage: number; since: string | null; contractUntil: string | null }
export interface StaffView { people: StaffPerson[]; places: { role: string; job: string; taken: number; places: number }[]; areas: { name: string; quality: number; usual: number; effect: string }[]; advice: string | null; weeklyWages: number; available: StaffPerson[] }
export interface StaffAnswer { verdict: 'ACCEPT' | 'WANTS_MORE' | 'REFUSES'; wage: number; reason: string }

// Academy
export interface Prospect { id: Id; name: string; age: number; nationality: string; position: string; foot: string; height: number | null; ability: number; potential: number; attributes: Record<string, number>; since: string; wage: number; contractUntil: string | null; leavesOn: string | null; advice: string | null }
export interface AcademyView { level: number; usual: number; coaching: number; extensionCost: number | null; extensionReady: string | null; nextIntake: string; assistant: boolean; prospects: Prospect[] }
export interface Brief { leagues: string[]; positions: string[]; minAge: number | null; maxAge: number | null; maxValue: number | null; priority: 'READY_NOW' | 'POTENTIAL' | 'VALUE' }
export interface Estimate { low: number; high: number }
export interface Scout { id: Id; name: string; country: string; judging: number; brief: Brief | null; playerId: Id | null; player: string | null; since: string | null }
export interface PlayerReport { id: Id; name: string; age: number; positions: string; nationality: string; clubId: Id | null; club: string; league: string; value: number; wage: number; contractUntil: string; ability: Estimate; potential: Estimate; knowledge: number; confidence: 'LOW' | 'MODERATE' | 'HIGH' | 'CERTAIN'; verdict: 'SIGN' | 'WATCH' | 'PASS'; match: number; scout: string; lastSeen: string }
export interface Recruitment { scouts: Scout[]; leagues: { code: string; name: string; country: string }[]; reports: PlayerReport[]; level: number }
export interface JobOffer { clubId: Id; club: string; primaryColor: string; league: string; country: string; position: number; clubs: number; reputation: number }
