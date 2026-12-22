/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

export type StudySerie = '9_fundamental' | '1_medio' | '2_medio' | '3_medio' | 'cursinho' | 'outro';

export type PlanId = 'free' | 'pro' | 'apex';

export type RegionBR = 'Norte' | 'Nordeste' | 'Centro-Oeste' | 'Sudeste' | 'Sul';

export interface UserProfile {
  name: string;
  email: string;
  password?: string; // only stored locally
  region?: RegionBR;
  state?: string;
  city?: string;
  confirmed?: boolean;
  serie?: StudySerie;
  targetScore?: number;
  hardSubjects?: string[];
  streak?: number;
  lastLoginDate?: string;
  avatar?: string;
  totalXp?: number;
  longestStreak?: number;
  plan?: PlanId;
  coins?: number;
  coinsRefreshedAt?: string;
}

export interface PendingUser {
  name: string;
  email: string;
  password: string;
  region: RegionBR;
  state: string;
  city: string;
  confirmationCode: string;
  createdAt: string;
}

export interface CompetencyScore {
  id: number;
  name: string; // Competência 1 a 5
  description: string;
  score: number; // 0 a 200
  feedback: string; // Detalhes e dicas de melhoria específicas para a competência
}

export interface EssayCorrection {
  id: string;
  title: string;
  text: string;
  score: number; // 0 - 1000
  generalFeedback: string;
  competencies: CompetencyScore[];
  strengths: string[];
  weaknesses: string[];
  date: string;
}

export interface Question {
  id: string;
  area: 'Matemática' | 'Humanas' | 'Natureza' | 'Linguagens';
  statement: string;
  options: {
    letter: 'A' | 'B' | 'C' | 'D' | 'E';
    text: string;
  }[];
  correctAnswer: 'A' | 'B' | 'C' | 'D' | 'E';
  explanation: string;
}

export type LessonBlockType = 'story' | 'explanation' | 'interactive' | 'challenge';

export interface LessonBlock {
  type: LessonBlockType;
  cabritoSpeech: string;
  content: string;
  options?: string[];
  correctIndex?: number;
  explanation?: string;
}

export interface LessonCycle {
  title: string;
  subtitle: string;
  cycles: LessonBlock[];
}

export interface AiQuestion {
  id: string;
  statement: string;
  options: Array<{ letter: string; text: string }>;
  correctAnswer: string;
  explanation: string;
  topic: string;
}

export interface TopicDifficulty {
  topic: string;
  subject: string;
  score: number;
  errorCount: number;
}
export interface SimuladoConfig {
  subject: 'Matemática' | 'Humanas' | 'Natureza' | 'Linguagens' | 'Geral';
  questionCount: number;
}

export interface SimuladoQuestion {
  id: string;
  /** Área real da questão (importa no simulado Geral). */
  area?: string;
  statement: string;
  options: {
    letter: 'A' | 'B' | 'C' | 'D' | 'E';
    text: string;
    image?: string;
  }[];
  correctAnswer: 'A' | 'B' | 'C' | 'D' | 'E';
  explanation: string;
  userAnswer?: 'A' | 'B' | 'C' | 'D' | 'E';
  image?: string;
  imageAlt?: string;
}

export interface SimuladoState {
  config: SimuladoConfig;
  questions: SimuladoQuestion[];
  currentQuestionIndex: number;
  timeLeft: number; // em segundos
  isActive: boolean;
  scorePercent?: number;
  averageTimeGasp?: number; // tempo médio por questão em segundos
  dateStarted?: string;
}

export interface ActivityLog {
  id: string;
  type: 'redacao' | 'pergunta' | 'simulado' | 'onboarding' | 'streak';
  title: string;
  description: string;
  timeAgo: string;
  date: string;
}

export interface WrongAnswer {
  subject: string;
  /** Método usado para resolver (ex.: Bhaskara). Detectado por IA. */
  method?: string;
  /** Assunto dentro da matéria (ex.: Adição e subtração de decimais). Detectado por IA. */
  topic?: string;
  source: 'simulado' | 'pergunta-ia' | 'redacao' | 'aula';
  timestamp: number;
}

export interface PraticaItem {
  title: string;
  statement: string;
  solution: string;
  tips?: string[];
}

export interface PraticaAula {
  subject?: string;
  topic?: string;
  practice: PraticaItem[];
  quiz: AiQuestion[];
}

export interface QuestionMeta {
  statement?: string;
  topic?: string;
  method?: string;
}

export interface LearningChapter {
  id: string;
  title: string;
  area: 'Humanas' | 'Linguagens' | 'Redação' | 'Natureza' | 'Matemática';
  description: string;
  level: number;
  maxLevel: number;
  unlocked: boolean;
  xpValue: number;
}

export type ExerciseType = 'choice' | 'true-false' | 'reorder' | 'matching';

export interface Exercise {
  id: string;
  type: ExerciseType;
  instructions: string;
  statement: string;

  // For 'choice'
  options?: { letter: string; text: string }[];
  correctLetter?: string;

  // For 'true-false'
  correctBoolean?: boolean;

  // For 'reorder'
  shuffledWords?: string[];
  correctSentenceWords?: string[];

  // For 'matching'
  matchingPairs?: { left: string; right: string }[];

  explanation: string;
}

export interface ItemParameters {
  a: number;
  b: number;
  c: number;
}

export interface QuestionResponse {
  id: string;
  userId: string;
  questionId: string;
  selectedAnswer: string;
  correctAnswer: string;
  isCorrect: boolean;
  subject: string;
  source: 'simulado' | 'pergunta-ia' | 'aula' | 'pratica';
  itemParams: ItemParameters;
  responseTimeMs?: number;
  createdAt: number;
}

export interface TriProfile {
  subjectThetas: Record<string, number>;
  totalResponses: Record<string, number>;
  lastUpdated: number;
}

export interface ChapterSection {
  type: 'introduction' | 'theory' | 'example' | 'exercise' | 'insight' | 'summary' | 'quiz';
  title: string;
  content: string;
  options?: string[];
  correctIndex?: number;
  explanation?: string;
  questions?: ChapterQuizQuestion[];
}

export interface ChapterQuizQuestion {
  statement: string;
  options: string[];
  correctIndex: number;
  explanation: string;
}

export interface ChapterLesson {
  chapterTitle: string;
  moduleTitle: string;
  subject: string;
  sections: ChapterSection[];
}

export interface CurriculumChapter {
  id: string;
  title: string;
  description: string;
  difficulty: 1 | 2 | 3;
  estimatedMinutes: number;
}

export interface CurriculumModule {
  id: string;
  title: string;
  description: string;
  chapters: CurriculumChapter[];
}

export interface CurriculumSubject {
  id: string;
  name: string;
  modules: CurriculumModule[];
}

export interface ChapterProgress {
  chapterId: string;
  completed: boolean;
  score: number;
  sectionsViewed: number;
  totalSections: number;
  startedAt: number;
  completedAt?: number;
}
